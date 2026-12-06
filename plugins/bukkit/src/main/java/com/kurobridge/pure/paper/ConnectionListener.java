// 玩家进出服事件桥接 + status 快照数据源（进出服后各补一帧，在线数变化点即推送点）
package com.kurobridge.pure.paper;

import com.kurobridge.pure.core.business.BridgeRelay;
import com.kurobridge.pure.core.business.BridgeRuntime;
import com.kurobridge.pure.core.business.TpsSampler;
import com.kurobridge.pure.core.protocol.message.StatusBody;
import com.kurobridge.pure.core.server.StatusCounts;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerKickEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/**
 * 进退服与踢出/封禁监听：
 *
 * <ul>
 *   <li>{@link PlayerJoinEvent}：上报 {@code join} + 一帧 {@code status} 快照；</li>
 *   <li>{@link PlayerKickEvent}：区分踢出（{@code kick}）与封禁（{@code ban}），并记录短时踢出标记；</li>
 *   <li>{@link PlayerQuitEvent}：若玩家刚刚触发踢出/封禁且配置开启 {@code suppressLeaveOnKick}，
 *       则抑制重复的普通 {@code leave} 事件，仍照常推送 {@code status} 快照保证在线数准确。</li>
 * </ul>
 */
public final class ConnectionListener implements Listener {

    private static final long KICK_DEDUP_WINDOW_MILLIS = 5_000L;

    private final BridgeRelay relay;
    private final TpsSampler fallbackTpsSampler;
    private final ConcurrentHashMap<UUID, Long> recentKicks = new ConcurrentHashMap<>();

    public ConnectionListener(BridgeRelay relay, TpsSampler fallbackTpsSampler) {
        this.relay = relay;
        this.fallbackTpsSampler = fallbackTpsSampler;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        recentKicks.remove(event.getPlayer().getUniqueId());
        relay.playerJoin(event.getPlayer().getName());
        relay.pushStatus(statusSnapshot());
    }

    @SuppressWarnings("deprecation") // getReason()：1.12.2 → 26.3 全版本存留（ADR-038）
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onKick(PlayerKickEvent event) {
        Player player = event.getPlayer();
        long now = System.currentTimeMillis();
        recentKicks.put(player.getUniqueId(), now);
        pruneExpiredKicks(now);

        String reason = Compat.stripLegacyColors(event.getReason()).trim();
        if (isPlayerBanned(player)) {
            relay.playerBan(player.getName(), reason, null);
        } else {
            relay.playerKick(player.getName(), reason, null);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID playerId = event.getPlayer().getUniqueId();
        Long kickedAt = recentKicks.remove(playerId);
        boolean wasRecentlyKicked =
                kickedAt != null && (System.currentTimeMillis() - kickedAt.longValue()) <= KICK_DEDUP_WINDOW_MILLIS;
        if (!(wasRecentlyKicked && relay.suppressLeaveOnKick())) {
            relay.playerLeave(event.getPlayer().getName());
        }
        relay.pushStatus(statusSnapshotAfterQuit(playerId));
    }

    private static boolean isPlayerBanned(Player player) {
        try {
            return player.isBanned();
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    private void pruneExpiredKicks(long now) {
        if (recentKicks.size() <= 64) {
            return;
        }
        recentKicks.entrySet().removeIf(entry -> (now - entry.getValue().longValue()) > KICK_DEDUP_WINDOW_MILLIS);
    }

    /** 实时采集当前服务器状态快照（含在线玩家名列表；供 join 与周期/实时 query 共用）。 */
    public static StatusBody captureStatus(TpsSampler fallbackTpsSampler) {
        Collection<? extends Player> online = Bukkit.getOnlinePlayers();
        List<String> playerNames = new ArrayList<>(online.size());
        for (Player player : online) {
            String name = player.getName();
            if (name != null && !name.isEmpty()) {
                playerNames.add(name);
            }
        }
        return new StatusBody(
                Compat.currentTps(fallbackTpsSampler), playerNames.size(), BridgeRuntime.uptimeSeconds(), playerNames);
    }

    /** join 后的状态快照（新玩家已入在线列表，现取即含新玩家的真实值）。 */
    private StatusBody statusSnapshot() {
        return captureStatus(fallbackTpsSampler);
    }

    /**
     * quit 后的状态快照：退出者尚未移出在线列表，现取在线列表并剔除退出者（双向稳健）。
     */
    private StatusBody statusSnapshotAfterQuit(UUID excluding) {
        Collection<? extends Player> online = Bukkit.getOnlinePlayers();
        List<UUID> onlineIds = new ArrayList<>(online.size());
        List<String> playerNames = new ArrayList<>(online.size());
        for (Player player : online) {
            onlineIds.add(player.getUniqueId());
            if (!excluding.equals(player.getUniqueId())) {
                String name = player.getName();
                if (name != null && !name.isEmpty()) {
                    playerNames.add(name);
                }
            }
        }
        return new StatusBody(
                Compat.currentTps(fallbackTpsSampler),
                StatusCounts.countExcluding(onlineIds, excluding),
                BridgeRuntime.uptimeSeconds(),
                playerNames);
    }
}
