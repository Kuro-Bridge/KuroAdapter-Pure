// BungeeCord / Waterfall 事件桥接：聊天（过滤命令与取消事件）/ 进服 / 退服 + status 快照
package com.kurobridge.pure.bungee;

import com.kurobridge.pure.core.business.BridgeRelay;
import com.kurobridge.pure.core.business.BridgeRuntime;
import com.kurobridge.pure.core.protocol.message.StatusBody;
import com.kurobridge.pure.core.server.StatusCounts;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import net.md_5.bungee.api.connection.ProxiedPlayer;
import net.md_5.bungee.api.event.ChatEvent;
import net.md_5.bungee.api.event.PlayerDisconnectEvent;
import net.md_5.bungee.api.event.PostLoginEvent;
import net.md_5.bungee.api.plugin.Listener;
import net.md_5.bungee.api.plugin.Plugin;
import net.md_5.bungee.event.EventHandler;

/**
 * 代理端事件监听（无死亡事件，不发 {@code death}）：
 *
 * <ul>
 *   <li>{@link ChatEvent}：过滤已取消事件与 {@code /} 命令，仅转发 {@link ProxiedPlayer} 发言；</li>
 *   <li>{@link PostLoginEvent}：上报 {@code join} 并推送 status 快照（{@code tps = 0.0} + 在线数 + JVM uptime）；</li>
 *   <li>{@link PlayerDisconnectEvent}：上报 {@code leave} 并按 {@link StatusCounts#countExcluding} 推送退出后真实在线数。</li>
 * </ul>
 */
final class BungeeEventListener implements Listener {

    private final Plugin plugin;
    private final BridgeRelay relay;

    BungeeEventListener(Plugin plugin, BridgeRelay relay) {
        this.plugin = plugin;
        this.relay = relay;
    }

    @EventHandler
    public void onChat(ChatEvent event) {
        if (event.isCancelled() || event.isCommand() || event.isProxyCommand()) {
            return;
        }
        if (!(event.getSender() instanceof ProxiedPlayer)) {
            return;
        }
        String message = event.getMessage();
        if (message == null || message.startsWith("/")) {
            return;
        }
        ProxiedPlayer player = (ProxiedPlayer) event.getSender();
        relay.gameChat(player.getName(), message);
    }

    @EventHandler
    public void onPostLogin(PostLoginEvent event) {
        relay.playerJoin(event.getPlayer().getName());
        relay.pushStatus(statusSnapshot());
    }

    @EventHandler
    public void onDisconnect(PlayerDisconnectEvent event) {
        relay.playerLeave(event.getPlayer().getName());
        relay.pushStatus(statusSnapshotAfterDisconnect(event.getPlayer().getUniqueId()));
    }

    private StatusBody statusSnapshot() {
        return new StatusBody(0.0, plugin.getProxy().getOnlineCount(), BridgeRuntime.uptimeSeconds());
    }

    private StatusBody statusSnapshotAfterDisconnect(UUID leavingId) {
        List<UUID> onlineIds = plugin.getProxy().getPlayers().stream()
                .map(ProxiedPlayer::getUniqueId)
                .collect(Collectors.toList());
        return new StatusBody(0.0, StatusCounts.countExcluding(onlineIds, leavingId), BridgeRuntime.uptimeSeconds());
    }
}
