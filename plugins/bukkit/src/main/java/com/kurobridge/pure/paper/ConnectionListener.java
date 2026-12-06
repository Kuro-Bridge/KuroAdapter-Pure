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
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/**
 * 进退服监听（主仓 ConnectionListener 同语义）：join/quit 各一帧事件 + 一帧 status 快照。
 * status 数据 = TPS（Paper 系走原生 1 分钟 TPS，纯 Spigot / CraftBukkit / Folia 不支持原生
 * getTPS 时回退 {@link TpsSampler} 20-tick 滑动窗口，clamp ≥0 保留 1 位小数）+ 在线数 + JVM uptime。
 */
public final class ConnectionListener implements Listener {

    private final BridgeRelay relay;
    private final TpsSampler fallbackTpsSampler;

    public ConnectionListener(BridgeRelay relay, TpsSampler fallbackTpsSampler) {
        this.relay = relay;
        this.fallbackTpsSampler = fallbackTpsSampler;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        relay.playerJoin(event.getPlayer().getName());
        relay.pushStatus(statusSnapshot());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        relay.playerLeave(event.getPlayer().getName());
        relay.pushStatus(statusSnapshotAfterQuit(event.getPlayer().getUniqueId()));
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
