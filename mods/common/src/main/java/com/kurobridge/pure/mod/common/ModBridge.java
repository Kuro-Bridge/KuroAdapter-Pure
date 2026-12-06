// 模组端统一桥接协调器：串联 BridgeRuntime / TpsSampler / StatusCounts 与游戏事件
package com.kurobridge.pure.mod.common;

import com.kurobridge.pure.core.business.BridgeRelay;
import com.kurobridge.pure.core.business.BridgeRuntime;
import com.kurobridge.pure.core.business.ConfigException;
import com.kurobridge.pure.core.business.TpsSampler;
import com.kurobridge.pure.core.protocol.message.StatusBody;
import com.kurobridge.pure.core.server.StatusCounts;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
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

    /** 重载命令权限节点（兼容可选权限 API）。 */
    public static final String RELOAD_PERMISSION = "kurobridge.reload";

    /** 重载命令默认 OP 等级门槛（>= 2 或控制台）。 */
    public static final int RELOAD_OP_LEVEL = 2;

    /** 广播命令权限节点（兼容可选权限 API）。 */
    public static final String BROADCAST_PERMISSION = "kurobridge.broadcast";

    /** 广播命令默认 OP 等级门槛（>= 2 或控制台）。 */
    public static final int BROADCAST_OP_LEVEL = 2;

    /** 1 分钟 TPS 采样窗口（60 秒 * 20 tick/s）。 */
    public static final int TPS_WINDOW_TICKS = 1200;

    /** 踢出/封禁与退服去重时间窗口（5 秒）。 */
    private static final long KICK_DEDUP_WINDOW_MILLIS = 5_000L;

    public static final String COMMAND_USAGE =
            "用法：/kurobridge reload | /kurobridge broadcast <公告内容>（受 forward.events.broadcast 开关控制）";

    public static final String BROADCAST_USAGE = "用法：/kurobridge broadcast <公告内容>";

    public static final String BROADCAST_SENT_MESSAGE = "已投递系统广播至 KuroBridge 绑定频道";

    public static final String BROADCAST_NOT_RUNNING_MESSAGE = "KuroBridgePure 未启用，无法发送系统广播";

    public static final String NOT_RUNNING_MESSAGE = "KuroBridgePure 未启用（配置非法或启动失败），无法重载";

    private final ModPlatform platform;
    private final ConcurrentHashMap<UUID, Long> recentKicks = new ConcurrentHashMap<>();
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
        recentKicks.clear();
        TpsSampler nextSampler = new TpsSampler(TPS_WINDOW_TICKS);
        BridgeRuntime nextRuntime =
                new BridgeRuntime(platform.configDirectory(), platform.modVersion(), platform.logger());
        BridgeRelay nextRelay;
        try {
            nextRelay = nextRuntime.start(
                    platform::runOnMainThread,
                    platform::broadcastPlainText,
                    command -> CompletableFuture.completedFuture(platform.executeConsoleCommand(command)),
                    () -> captureStatus(nextSampler),
                    platform.whitelistGateway());
        } catch (ConfigException invalid) {
            platform.logger().error(invalid.getMessage(), invalid);
            throw invalid;
        }
        this.tpsSampler = nextSampler;
        this.runtime = nextRuntime;
        this.relay = nextRelay;
    }

    /** 服务器关闭（SERVER_STOPPING）时调用：优雅关闭 WS 服务端（已握手对端 close 1001）。 */
    public synchronized void stop() {
        recentKicks.clear();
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

    /** 玩家进服事件（无 UUID 重载，保持向后兼容）：发送 join 帧并附带最新 status 快照。 */
    public void onPlayerJoin(String playerName) {
        onPlayerJoin(playerName, null);
    }

    /** 玩家进服事件：清理残留踢出标记，发送 join 帧并附带含在线玩家名单的 status 快照。 */
    public void onPlayerJoin(String playerName, UUID playerUuid) {
        if (playerUuid != null) {
            recentKicks.remove(playerUuid);
        }
        BridgeRelay current = relay;
        if (current == null || playerName == null) {
            return;
        }
        current.playerJoin(playerName);
        current.pushStatus(captureStatus(tpsSampler));
    }

    /**
     * 玩家退服事件：若玩家在 5 秒内刚被踢出/封禁且 {@code suppressLeaveOnKick=true} 则抑制重复
     * {@code leave} 帧；始终推送剔除退出者 UUID 后的真实 status 快照（含在线玩家名单）。
     */
    public void onPlayerLeave(String playerName, UUID playerUuid) {
        boolean wasRecentlyKicked = false;
        if (playerUuid != null) {
            Long kickedAt = recentKicks.remove(playerUuid);
            wasRecentlyKicked =
                    kickedAt != null && (System.currentTimeMillis() - kickedAt.longValue()) <= KICK_DEDUP_WINDOW_MILLIS;
        }
        BridgeRelay current = relay;
        if (current == null || playerName == null) {
            return;
        }
        if (!(wasRecentlyKicked && current.suppressLeaveOnKick())) {
            current.playerLeave(playerName);
        }
        current.pushStatus(captureStatusAfterLeave(playerUuid));
    }

    /** 玩家死亡事件：剥离 {@code §} 色码，空消息兜空串。 */
    public void onPlayerDeath(String playerName, String rawDeathMessage) {
        BridgeRelay current = relay;
        if (current == null || playerName == null) {
            return;
        }
        current.playerDeath(playerName, TextFormat.cleanDeathMessage(rawDeathMessage));
    }

    /** 玩家达成进度/成就事件：自动过滤 {@code recipes/*} 配方解锁与空标题，剥离 {@code §} 色码。 */
    public void onPlayerAdvancement(String playerName, String advancementKey, String title, String frameType) {
        BridgeRelay current = relay;
        if (current == null
                || playerName == null
                || playerName.isEmpty()
                || advancementKey == null
                || advancementKey.isEmpty()) {
            return;
        }
        if (advancementKey.startsWith("recipes/") || advancementKey.contains(":recipes/")) {
            return;
        }
        String cleanTitle = TextFormat.stripLegacyColors(title).trim();
        if (cleanTitle.isEmpty()) {
            return;
        }
        current.playerAdvancement(playerName, advancementKey, cleanTitle, frameType);
    }

    /** 玩家被踢出或封禁事件：记录 5 秒去重标记，剥离 {@code §} 色码后发出 {@code ban} 或 {@code kick} 帧。 */
    public void onPlayerKickOrBan(String playerName, UUID playerUuid, String rawReason, boolean banned) {
        BridgeRelay current = relay;
        if (current == null || playerName == null || playerName.isEmpty()) {
            return;
        }
        if (playerUuid != null) {
            long now = System.currentTimeMillis();
            recentKicks.put(playerUuid, now);
            pruneExpiredKicks(now);
        }
        String reason = TextFormat.stripLegacyColors(rawReason).trim();
        if (banned) {
            current.playerBan(playerName, reason, null);
        } else {
            current.playerKick(playerName, reason, null);
        }
    }

    /** 受控系统广播入口（供 {@code /kurobridge broadcast} 调用）。 */
    public boolean broadcast(String message, String source, String level) {
        BridgeRelay current = relay;
        if (current == null || message == null || message.trim().isEmpty()) {
            return false;
        }
        current.systemBroadcast(message.trim(), source, level);
        return true;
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

    private StatusBody captureStatus(TpsSampler sampler) {
        Map<UUID, String> online = platform.onlinePlayers();
        List<String> playerNames = new ArrayList<>(online.size());
        for (String name : online.values()) {
            if (name != null && !name.isEmpty()) {
                playerNames.add(name);
            }
        }
        double tps = sampler == null ? 0.0 : sampler.currentTps();
        return new StatusBody(tps, online.size(), BridgeRuntime.uptimeSeconds(), playerNames);
    }

    private StatusBody captureStatusAfterLeave(UUID excluding) {
        if (excluding == null) {
            return captureStatus(tpsSampler);
        }
        Map<UUID, String> online = platform.onlinePlayers();
        List<String> playerNames = new ArrayList<>(online.size());
        for (Map.Entry<UUID, String> entry : online.entrySet()) {
            if (!excluding.equals(entry.getKey())) {
                String name = entry.getValue();
                if (name != null && !name.isEmpty()) {
                    playerNames.add(name);
                }
            }
        }
        int onlineCount = StatusCounts.countExcluding(online.keySet(), excluding);
        return new StatusBody(currentTps(), onlineCount, BridgeRuntime.uptimeSeconds(), playerNames);
    }

    private void pruneExpiredKicks(long now) {
        if (recentKicks.size() <= 64) {
            return;
        }
        recentKicks.entrySet().removeIf(entry -> (now - entry.getValue().longValue()) > KICK_DEDUP_WINDOW_MILLIS);
    }

    private double currentTps() {
        TpsSampler sampler = tpsSampler;
        return sampler == null ? 0.0 : sampler.currentTps();
    }
}
