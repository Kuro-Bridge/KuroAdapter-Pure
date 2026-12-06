// 通用业务 Relay：游戏事件按绑定频道 fan-out 出帧 + BusinessHooks 入站 + status 快照单一来源
package com.kurobridge.pure.core.business;

import com.kurobridge.pure.core.protocol.Frame;
import com.kurobridge.pure.core.protocol.Frames;
import com.kurobridge.pure.core.protocol.message.BindingsUpdatedBody;
import com.kurobridge.pure.core.protocol.message.CommandBody;
import com.kurobridge.pure.core.protocol.message.CommandResultBody;
import com.kurobridge.pure.core.protocol.message.DeathBody;
import com.kurobridge.pure.core.protocol.message.GameChatBody;
import com.kurobridge.pure.core.protocol.message.JoinBody;
import com.kurobridge.pure.core.protocol.message.LeaveBody;
import com.kurobridge.pure.core.protocol.message.PlatformChatBody;
import com.kurobridge.pure.core.protocol.message.StatusBody;
import com.kurobridge.pure.core.server.BusinessHooks;
import com.kurobridge.pure.core.server.KbLogger;
import com.kurobridge.pure.core.server.PureWsServer;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * 平台无关的业务 Relay（对齐主仓 bridge/core/src/relay.ts 的装配语义；Bukkit / Bungee / Velocity 共用）：
 *
 * <ul>
 *   <li>游戏→平台：各平台监听器上报原始事件，按绑定表逐频道出帧广播给全部已握手对端
 *       （无绑定/无对端不出帧）；</li>
 *   <li>status：更新快照与推送同一入口 {@link #pushStatus}（query kind=status 读同一快照，
 *       不做成两份状态）；</li>
 *   <li>平台→游戏 / command：实现 {@link BusinessHooks}（协议层经 BusinessScheduler 派发进来——
 *       onPlatformChat 格式化 {@code <sender> content} 交由平台广播回调；onCommand 经
 *       {@link AdminTable} 鉴权后交由平台命令执行器）。</li>
 * </ul>
 */
public final class BridgeRelay implements BusinessHooks {

    private final BindingStore bindings;
    private final ForwardRules rules;
    private volatile AdminTable admins;
    private final Consumer<String> platformChatBroadcaster;
    private final Function<String, CompletableFuture<CommandResultBody>> commandExecutor;
    private final KbLogger logger;
    private volatile PureWsServer server;
    private volatile StatusBody latestStatus;

    public BridgeRelay(
            BindingStore bindings,
            ForwardRules rules,
            AdminTable admins,
            Consumer<String> platformChatBroadcaster,
            Function<String, CompletableFuture<CommandResultBody>> commandExecutor,
            KbLogger logger) {
        this.bindings = Objects.requireNonNull(bindings, "bindings");
        this.rules = Objects.requireNonNull(rules, "rules");
        this.admins = Objects.requireNonNull(admins, "admins");
        this.platformChatBroadcaster = Objects.requireNonNull(platformChatBroadcaster, "platformChatBroadcaster");
        this.commandExecutor = Objects.requireNonNull(commandExecutor, "commandExecutor");
        this.logger = Objects.requireNonNull(logger, "logger");
    }

    /** PureWsServer 注入位（startAndWait 之后、监听器注册之前调用——无并发窗口）。 */
    public void attach(PureWsServer server) {
        this.server = server;
    }

    /** 管理员表原子换入（reload 用；volatile 交换，语义 = 下一次 command 判定即用新表）。 */
    public void replaceAdmins(AdminTable next) {
        this.admins = Objects.requireNonNull(next, "next");
    }

    // ---- 游戏→平台事件 fan-out ----

    /** 聊天（每绑定频道一帧 chat）。 */
    public void gameChat(String playerName, String content) {
        fanout(channel -> Frames.gameChat(new GameChatBody(channel, playerName, content)));
    }

    /** 进服（每绑定频道一帧 join）。 */
    public void playerJoin(String playerName) {
        fanout(channel -> Frames.join(new JoinBody(channel, playerName)));
    }

    /** 退服（每绑定频道一帧 leave）。 */
    public void playerLeave(String playerName) {
        fanout(channel -> Frames.leave(new LeaveBody(channel, playerName)));
    }

    /** 死亡（每绑定频道一帧 death；代理端无死亡事件，不调用此方法）。 */
    public void playerDeath(String player, String message) {
        fanout(channel -> Frames.death(new DeathBody(channel, player, message)));
    }

    /** status 单一入口：先落快照再广播（缓存与推送同源）。 */
    public void pushStatus(StatusBody snapshot) {
        latestStatus = snapshot;
        PureWsServer current = server;
        if (current != null) {
            current.broadcast(Frames.status(snapshot));
        }
    }

    /** 绑定表变更 → bindings_updated（完整列表）广播（ConfigBindingStore 监听体）。 */
    public void bindingsUpdated() {
        PureWsServer current = server;
        if (current != null) {
            current.broadcast(Frames.bindingsUpdated(new BindingsUpdatedBody(bindings.boundChannels())));
        }
    }

    // ---- BusinessHooks：WS 入站 → 游戏 ----

    /**
     * 平台→游戏聊天：绑定频道过滤（未绑定 → debug 丢弃）→ 全服广播纯文本一行 {@code <sender> content}。
     */
    @Override
    public void onPlatformChat(PlatformChatBody body) {
        if (!bindings.isBound(body.channel()) || !rules.shouldForwardToGame(body.channel())) {
            logger.debug(String.format("平台消息来自未绑定频道 %s，丢弃", body.channel()));
            return;
        }
        platformChatBroadcaster.accept("<" + body.sender() + "> " + body.content());
    }

    /**
     * command 请求（管理员判定 + 派发全在本方法）：
     * 非管理员 → forbidden（warn 日志，不执行）；管理员 → 透传执行（无命令白名单——ADR-027）。
     */
    @Override
    public CompletableFuture<CommandResultBody> onCommand(CommandBody body) {
        if (!admins.isAdmin(body.source().channel(), body.source().userId())) {
            logger.warn(String.format(
                    "非管理员来源执行命令被拒绝：channel=%s userId=%s command=%s",
                    body.source().channel(), body.source().userId(), body.command()));
            return CompletableFuture.completedFuture(CommandResultBody.failure("forbidden"));
        }
        return commandExecutor.apply(body.command());
    }

    @Override
    public Optional<StatusBody> latestStatus() {
        return Optional.ofNullable(latestStatus);
    }

    /** 逐绑定频道出帧（ForwardRules 二次策略位当前恒放行）。 */
    private void fanout(Function<String, Frame> frameFor) {
        PureWsServer current = server;
        if (current == null) {
            return;
        }
        for (String channel : bindings.boundChannels()) {
            if (rules.shouldForwardToPlatform(channel)) {
                current.broadcast(frameFor.apply(channel));
            }
        }
    }
}
