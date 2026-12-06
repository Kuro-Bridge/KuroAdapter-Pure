// 模组端统一桥接协调器：串联 BridgeRuntime / TpsSampler / StatusCounts 与游戏事件
package com.kurobridge.pure.mod.common;

import com.kurobridge.pure.core.business.BridgeRelay;
import com.kurobridge.pure.core.business.BridgeRuntime;
import com.kurobridge.pure.core.business.ConfigException;
import com.kurobridge.pure.core.business.TpsSampler;
import com.kurobridge.pure.core.protocol.message.StatusBody;
import com.kurobridge.pure.core.server.StatusCounts;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/**
 * 跨 Loader（Fabric / NeoForge）公共桥接控制器。
 *
 * <p>复用 {@code :core} 的 {@link BridgeRuntime}、{@link BridgeRelay}、{@link TpsSampler} 与
 * {@link StatusCounts}，将各 Loader 缩减为事件注册、命令注册与原版 {@code MinecraftServer}
 * 薄适配层。
 */
public final class ModBridge {

    /** 配置文件子目录名（{@code <服务器根>/config/kurobridge-pure}）。 */
    public static final String CONFIG_DIR_NAME = "kurobridge-pure";

    /** 管理命令权限节点（兼容可选权限 API）。 */
    public static final String RELOAD_PERMISSION = "kurobridge.reload";

    /** 管理命令默认 OP 等级门槛（>= 2 或控制台）。 */
    public static final int RELOAD_OP_LEVEL = 2;

    /** 1 分钟 TPS 采样窗口（60 秒 * 20 tick/s）。 */
    public static final int TPS_WINDOW_TICKS = 1200;

    public static final String COMMAND_USAGE = "用法：/kurobridge reload（重载配置：绑定频道/管理员表热更；token/ws/server.id 待重启生效）";

    public static final String NOT_RUNNING_MESSAGE = "KuroBridgePure 未启用（配置非法或启动失败），无法重载";

    private final ModPlatform platform;
    private volatile BridgeRuntime runtime;
    private volatile BridgeRelay relay;
    private volatile TpsSampler tpsSampler;

    public ModBridge(ModPlatform platform) {
        this.platform = Objects.requireNonNull(platform, "platform");
    }

    /**
     * 服务器启动完成后调用：引导配置、校验非空 token、启动 WS 服务端并初始化 1 分钟 TPS 采样器。
     * 配置非法或端口绑定失败时记录错误并向上抛出（fail-fast）。
     */
    public synchronized void start() {
        if (runtime != null) {
            return;
        }
        BridgeRuntime nextRuntime =
                new BridgeRuntime(platform.configDirectory(), platform.modVersion(), platform.logger());
        BridgeRelay nextRelay;
        try {
            nextRelay = nextRuntime.start(
                    platform::runOnMainThread,
                    platform::broadcastPlainText,
                    command -> CompletableFuture.completedFuture(platform.executeConsoleCommand(command)));
        } catch (ConfigException invalid) {
            platform.logger().error(invalid.getMessage(), invalid);
            throw invalid;
        }
        this.tpsSampler = new TpsSampler(TPS_WINDOW_TICKS);
        this.runtime = nextRuntime;
        this.relay = nextRelay;
    }

    /** 服务器关闭（SERVER_STOPPING）时调用：优雅关闭 WS 服务端（已握手对端 close 1001）。 */
    public synchronized void stop() {
        BridgeRuntime current = runtime;
        runtime = null;
        relay = null;
        tpsSampler = null;
        if (current != null) {
            current.shutdown();
        }
    }

    /** 当前桥接是否处于运行状态。 */
    public boolean isRunning() {
        BridgeRuntime current = runtime;
        return current != null && current.isRunning();
    }

    /** 每个服务端 tick 结束时调用，驱动 1 分钟滑动窗口 TPS 采样。 */
    public void onServerTick() {
        TpsSampler sampler = tpsSampler;
        if (sampler != null) {
            sampler.onTick();
        }
    }

    /** 玩家聊天事件（仅玩家源，非系统广播）。 */
    public void onPlayerChat(String playerName, String message) {
        BridgeRelay current = relay;
        if (current == null || playerName == null || message == null) {
            return;
        }
        current.gameChat(playerName, message);
    }

    /** 玩家进服事件：发送 join 帧并附带最新 status 快照。 */
    public void onPlayerJoin(String playerName) {
        BridgeRelay current = relay;
        if (current == null || playerName == null) {
            return;
        }
        current.playerJoin(playerName);
        current.pushStatus(
                new StatusBody(currentTps(), platform.onlinePlayerUuids().size(), BridgeRuntime.uptimeSeconds()));
    }

    /**
     * 玩家退服事件：发送 leave 帧并附带剔除退出者 UUID 后的真实 status 快照。
     */
    public void onPlayerLeave(String playerName, UUID playerUuid) {
        BridgeRelay current = relay;
        if (current == null || playerName == null) {
            return;
        }
        current.playerLeave(playerName);
        long onlineCount = playerUuid == null
                ? platform.onlinePlayerUuids().size()
                : StatusCounts.countExcluding(platform.onlinePlayerUuids(), playerUuid);
        current.pushStatus(new StatusBody(currentTps(), onlineCount, BridgeRuntime.uptimeSeconds()));
    }

    /** 玩家死亡事件：剥离 {@code §} 色码，空消息兜空串。 */
    public void onPlayerDeath(String playerName, String rawDeathMessage) {
        BridgeRelay current = relay;
        if (current == null || playerName == null) {
            return;
        }
        current.playerDeath(playerName, TextFormat.cleanDeathMessage(rawDeathMessage));
    }

    /** 执行 {@code /kurobridge reload} 热重载并将回执行输出到 {@code feedback}。 */
    public void reload(Consumer<String> feedback) {
        Objects.requireNonNull(feedback, "feedback");
        BridgeRuntime current = runtime;
        if (current == null) {
            feedback.accept(NOT_RUNNING_MESSAGE);
            return;
        }
        current.reload(feedback);
    }

    /** 当前实际监听端口（测试/诊断用；未启动返回 -1）。 */
    public int boundPort() {
        BridgeRuntime current = runtime;
        return current == null ? -1 : current.boundPort();
    }

    private double currentTps() {
        TpsSampler sampler = tpsSampler;
        return sampler == null ? 0.0 : sampler.currentTps();
    }
}
