// 通用业务 Relay：游戏事件按绑定频道 fan-out 出帧 + BusinessHooks 入站 + status 快照单一来源
package com.kurobridge.pure.core.business;

import com.kurobridge.pure.core.protocol.ErrorCodes;
import com.kurobridge.pure.core.protocol.Frame;
import com.kurobridge.pure.core.protocol.Frames;
import com.kurobridge.pure.core.protocol.message.AdvancementBody;
import com.kurobridge.pure.core.protocol.message.BanBody;
import com.kurobridge.pure.core.protocol.message.BindingsUpdatedBody;
import com.kurobridge.pure.core.protocol.message.BroadcastBody;
import com.kurobridge.pure.core.protocol.message.CommandBody;
import com.kurobridge.pure.core.protocol.message.CommandResultBody;
import com.kurobridge.pure.core.protocol.message.DeathBody;
import com.kurobridge.pure.core.protocol.message.GameChatBody;
import com.kurobridge.pure.core.protocol.message.JoinBody;
import com.kurobridge.pure.core.protocol.message.KickBody;
import com.kurobridge.pure.core.protocol.message.LeaveBody;
import com.kurobridge.pure.core.protocol.message.PlatformChatBody;
import com.kurobridge.pure.core.protocol.message.ServerLifecycleBody;
import com.kurobridge.pure.core.protocol.message.ServerSwitchBody;
import com.kurobridge.pure.core.protocol.message.StatusBody;
import com.kurobridge.pure.core.server.BusinessHooks;
import com.kurobridge.pure.core.server.KbLogger;
import com.kurobridge.pure.core.server.PureWsServer;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * 平台无关的业务 Relay（对齐主仓 bridge/core/src/relay.ts 的装配语义；Bukkit / Bungee / Velocity 共用）：
 *
 * <ul>
 *   <li>游戏→平台：各平台监听器上报原始事件，经 {@link ForwardRules} 判定后按绑定表逐频道出帧广播给全部已握手对端
 *       （无绑定/无对端/被策略拦截不出帧）；</li>
 *   <li>status：更新快照与推送同一入口 {@link #pushStatus}；{@link #latestStatus()} 支持结合平台实时采集器返回最新状态；</li>
 *   <li>生命周期：通过 {@link #serverStart} / {@link #serverStop} 广播服务器启停通知；</li>
 *   <li>平台→游戏 / command：实现 {@link BusinessHooks}（协议层经 BusinessScheduler 派发进来——
 *       onPlatformChat 经绑定表与 {@link ForwardRules} 过滤后格式化 {@code <sender> content} 交由平台广播回调；
 *       onCommand 经 {@link AdminTable} 鉴权后交由平台命令执行器）。</li>
 * </ul>
 */
public final class BridgeRelay implements BusinessHooks {

    private final BindingStore bindings;
    private volatile ForwardRules rules;
    private volatile AdminTable admins;
    private volatile MessageFormatter messageFormatter;
    private volatile WhitelistService whitelistService;
    private final Consumer<String> platformChatBroadcaster;
    private final Function<String, CompletableFuture<CommandResultBody>> commandExecutor;
    private final KbLogger logger;
    private volatile PureWsServer server;
    private volatile String serverId;
    private volatile StatusBody latestStatus;
    private volatile Supplier<StatusBody> statusCollector;
    private volatile boolean liveQueryEnabled = true;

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
        this.messageFormatter = MessageFormatter.defaults();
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

    /** 转发规则原子换入（reload 用；volatile 交换，语义 = 下一次转发判定即用新规则）。 */
    public void replaceRules(ForwardRules next) {
        this.rules = Objects.requireNonNull(next, "next");
    }

    /** 消息展示格式化器原子换入（reload 用；volatile 交换，语义 = 下一次平台聊天即用新格式）。 */
    public void replaceFormatter(MessageFormatter next) {
        this.messageFormatter = Objects.requireNonNull(next, "next");
    }

    /** 注入白名单自助与审批服务（可选；Bukkit/Paper 端接入 PaperWhitelistGateway）。 */
    public void setWhitelistService(WhitelistService whitelistService) {
        this.whitelistService = whitelistService;
    }

    /** 注入平台实时状态采集器（可选；用于 query status/players 实时采样）。 */
    public void setStatusCollector(Supplier<StatusBody> statusCollector) {
        this.statusCollector = statusCollector;
    }

    /** 配置 query status/players 是否优先实时采集（默认 true）。 */
    public void setLiveQueryEnabled(boolean liveQueryEnabled) {
        this.liveQueryEnabled = liveQueryEnabled;
    }

    /** 设置服务端实例标识（统一注入所有出站事件体，便于多服聚合与去重）。 */
    public void setServerId(String serverId) {
        this.serverId = serverId != null && !serverId.isEmpty() ? serverId : null;
    }

    /** 当前服务端实例标识（未配置时为 null）。 */
    public String serverId() {
        return serverId;
    }

    /** 当前转发规则是否要求踢出/封禁时抑制重复的 leave 事件。 */
    public boolean suppressLeaveOnKick() {
        return rules.suppressLeaveOnKick();
    }

    // ---- 游戏→平台事件 fan-out ----

    /** 聊天（每绑定频道一帧 chat）。 */
    public void gameChat(String playerName, String content) {
        gameChat(playerName, content, null);
    }

    /** 聊天（附带代理端可选子服名 serverName）。 */
    public void gameChat(String playerName, String content, String serverName) {
        String currentServerId = this.serverId;
        fanout(
                "chat",
                content,
                channel ->
                        Frames.gameChat(new GameChatBody(channel, playerName, content, currentServerId, serverName)));
    }

    /** 进服（每绑定频道一帧 join）。 */
    public void playerJoin(String playerName) {
        playerJoin(playerName, null);
    }

    /** 进服（附带代理端可选子服名 serverName）。 */
    public void playerJoin(String playerName, String serverName) {
        String currentServerId = this.serverId;
        fanout("join", null, channel -> Frames.join(new JoinBody(channel, playerName, currentServerId, serverName)));
    }

    /** 退服（每绑定频道一帧 leave）。 */
    public void playerLeave(String playerName) {
        playerLeave(playerName, null);
    }

    /** 退服（附带代理端可选子服名 serverName）。 */
    public void playerLeave(String playerName, String serverName) {
        String currentServerId = this.serverId;
        fanout("leave", null, channel -> Frames.leave(new LeaveBody(channel, playerName, currentServerId, serverName)));
    }

    /** 死亡（每绑定频道一帧 death；代理端无死亡事件，不调用此方法）。 */
    public void playerDeath(String player, String message) {
        playerDeath(player, message, null);
    }

    /** 死亡（附带可选子服名 serverName）。 */
    public void playerDeath(String player, String message, String serverName) {
        String currentServerId = this.serverId;
        fanout(
                "death",
                message,
                channel -> Frames.death(new DeathBody(channel, player, message, currentServerId, serverName)));
    }

    /** 玩家达成进度/成就（每绑定频道一帧 advancement）。 */
    public void playerAdvancement(String playerName, String advancementKey, String title, String frameType) {
        playerAdvancement(playerName, advancementKey, title, frameType, null);
    }

    /** 玩家达成进度/成就（附带可选子服名 serverName）。 */
    public void playerAdvancement(
            String playerName, String advancementKey, String title, String frameType, String serverName) {
        String currentServerId = this.serverId;
        fanout(
                "advancement",
                title,
                channel -> Frames.advancement(new AdvancementBody(
                        channel, playerName, advancementKey, title, frameType, currentServerId, serverName)));
    }

    /** 玩家被踢出（每绑定频道一帧 kick，与正常 leave 区分）。 */
    public void playerKick(String playerName, String reason, String operator) {
        playerKick(playerName, reason, operator, null);
    }

    /** 玩家被踢出（附带可选子服名 serverName）。 */
    public void playerKick(String playerName, String reason, String operator, String serverName) {
        String currentServerId = this.serverId;
        fanout(
                "kick",
                reason,
                channel ->
                        Frames.kick(new KickBody(channel, playerName, reason, operator, currentServerId, serverName)));
    }

    /** 玩家被封禁（每绑定频道一帧 ban，与正常 leave 区分）。 */
    public void playerBan(String playerName, String reason, String operator) {
        playerBan(playerName, reason, operator, null);
    }

    /** 玩家被封禁（附带可选子服名 serverName）。 */
    public void playerBan(String playerName, String reason, String operator, String serverName) {
        String currentServerId = this.serverId;
        fanout(
                "ban",
                reason,
                channel -> Frames.ban(new BanBody(channel, playerName, reason, operator, currentServerId, serverName)));
    }

    /** 受控系统/插件广播（每绑定频道一帧 broadcast，受 ForwardRules broadcast 开关与内容过滤约束）。 */
    public void systemBroadcast(String content) {
        systemBroadcast(content, "system", "info", null);
    }

    /** 受控系统/插件广播（自定义 source 与 level：info/warn/error）。 */
    public void systemBroadcast(String content, String source, String level) {
        systemBroadcast(content, source, level, null);
    }

    /** 受控系统/插件广播（附带可选子服名 serverName）。 */
    public void systemBroadcast(String content, String source, String level, String serverName) {
        if (content == null || content.isEmpty()) {
            return;
        }
        String currentServerId = this.serverId;
        fanout(
                "broadcast",
                content,
                channel -> Frames.broadcast(
                        new BroadcastBody(channel, content, source, level, currentServerId, serverName)));
    }

    /** 代理端玩家跨服切换（每绑定频道一帧 server_switch）。 */
    public void serverSwitch(String playerName, String fromServer, String toServer) {
        if (playerName == null
                || playerName.isEmpty()
                || fromServer == null
                || fromServer.isEmpty()
                || toServer == null
                || toServer.isEmpty()) {
            return;
        }
        String currentServerId = this.serverId;
        fanout(
                "server_switch",
                null,
                channel -> Frames.serverSwitch(
                        new ServerSwitchBody(channel, playerName, fromServer, toServer, currentServerId, toServer)));
    }

    /** status 单一入口：统一注入 serverId，先落快照再按转发规则广播（缓存与推送同源）。 */
    public void pushStatus(StatusBody snapshot) {
        StatusBody enriched = snapshot == null ? null : snapshot.withServerIdIfAbsent(this.serverId);
        latestStatus = enriched;
        PureWsServer current = server;
        if (current != null
                && enriched != null
                && rules.shouldForward(ForwardRules.Context.gameToPlatform(null, "status", null))) {
            current.broadcast(Frames.status(enriched));
        }
    }

    /** 服务器启动就绪通知（无 channel，全服广播）。 */
    public void serverStart(String serverId) {
        serverStart(serverId, System.currentTimeMillis());
    }

    /** 服务器启动就绪通知（显式时间戳，便于测试）。 */
    public void serverStart(String serverId, long timestamp) {
        PureWsServer current = server;
        if (current != null && rules.shouldForward(ForwardRules.Context.gameToPlatform(null, "server_start", null))) {
            current.broadcast(Frames.serverStart(new ServerLifecycleBody(serverId, timestamp)));
        }
    }

    /** 服务器即将关闭通知（无 channel，应在关闭 WS 连接前调用）。 */
    public void serverStop(String serverId) {
        serverStop(serverId, System.currentTimeMillis());
    }

    /** 服务器即将关闭通知（显式时间戳，便于测试）。 */
    public void serverStop(String serverId, long timestamp) {
        PureWsServer current = server;
        if (current != null && rules.shouldForward(ForwardRules.Context.gameToPlatform(null, "server_stop", null))) {
            current.broadcast(Frames.serverStop(new ServerLifecycleBody(serverId, timestamp)));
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
     * 平台→游戏聊天：绑定频道过滤 + 转发规则过滤（未绑定或被拦截 → debug 丢弃）→
     * 经 {@link MessageFormatter} 按可配置模板渲染后交由平台广播器。
     */
    @Override
    public void onPlatformChat(PlatformChatBody body) {
        if (!bindings.isBound(body.channel())) {
            logger.debug(String.format("平台消息来自未绑定频道 %s，丢弃", body.channel()));
            return;
        }
        if (!rules.shouldForward(ForwardRules.Context.platformToGame(body.channel(), "chat", body.content()))) {
            logger.debug(String.format("平台消息被转发规则拦截（channel=%s），丢弃", body.channel()));
            return;
        }
        platformChatBroadcaster.accept(messageFormatter.formatPlatformChat(body));
    }

    /**
     * command 请求（白名单结构化路由 + 细粒度权限判定 + 派发）：
     * 若命中 {@link WhitelistService} 结构化白名单路由则优先交其处理；否则经 {@link AdminTable#canExecute}
     * 判定（管理员白/黑名单、权限组、普通群友安全命令白名单）；未授权 → forbidden（warn 日志，不执行）。
     */
    @Override
    public CompletableFuture<CommandResultBody> onCommand(CommandBody body) {
        boolean channelBound = bindings.isBound(body.source().channel());
        WhitelistService currentWhitelist = this.whitelistService;
        if (currentWhitelist != null) {
            CompletableFuture<CommandResultBody> handled = currentWhitelist.tryHandle(body, this.admins, channelBound);
            if (handled != null) {
                return handled;
            }
        }
        if (!admins.canExecute(body.source().channel(), body.source().userId(), body.command(), channelBound)) {
            logger.warn(String.format(
                    "未授权来源执行命令被拒绝：channel=%s userId=%s command=%s",
                    body.source().channel(), body.source().userId(), body.command()));
            return CompletableFuture.completedFuture(CommandResultBody.failure("forbidden", ErrorCodes.FORBIDDEN));
        }
        return commandExecutor.apply(body.command());
    }

    /**
     * 获取最新状态快照：若已注册实时采集器且（尚无缓存 或 配置允许实时采集），优先实时采集并刷新缓存；
     * 实时采集失败时回退已有缓存。
     */
    @Override
    public Optional<StatusBody> latestStatus() {
        StatusBody cached = latestStatus;
        Supplier<StatusBody> collector = statusCollector;
        if (collector != null && (cached == null || liveQueryEnabled)) {
            try {
                StatusBody fresh = collector.get();
                if (fresh != null) {
                    StatusBody enriched = fresh.withServerIdIfAbsent(this.serverId);
                    latestStatus = enriched;
                    return Optional.of(enriched);
                }
            } catch (RuntimeException failure) {
                logger.warn("实时采集服务器状态失败，回退缓存快照：" + failure.getMessage());
            }
        }
        return Optional.ofNullable(cached);
    }

    /** 逐绑定频道出帧（按方向、频道、事件类型与文本内容过 ForwardRules）。 */
    private void fanout(String eventType, String content, Function<String, Frame> frameFor) {
        PureWsServer current = server;
        if (current == null) {
            return;
        }
        ForwardRules currentRules = rules;
        for (String channel : bindings.boundChannels()) {
            if (currentRules.shouldForward(ForwardRules.Context.gameToPlatform(channel, eventType, content))) {
                current.broadcast(frameFor.apply(channel));
            }
        }
    }
}
