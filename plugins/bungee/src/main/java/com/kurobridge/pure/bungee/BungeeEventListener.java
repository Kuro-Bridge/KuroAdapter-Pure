// BungeeCord / Waterfall 事件桥接：聊天（过滤命令与取消事件）/ 进服 / 跨服切换 / 退服 + status 快照
package com.kurobridge.pure.bungee;

import com.kurobridge.pure.core.business.BridgeRelay;
import com.kurobridge.pure.core.business.BridgeRuntime;
import com.kurobridge.pure.core.protocol.message.StatusBody;
import com.kurobridge.pure.core.server.StatusCounts;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import net.md_5.bungee.api.config.ServerInfo;
import net.md_5.bungee.api.connection.ProxiedPlayer;
import net.md_5.bungee.api.connection.Server;
import net.md_5.bungee.api.event.ChatEvent;
import net.md_5.bungee.api.event.PlayerDisconnectEvent;
import net.md_5.bungee.api.event.PostLoginEvent;
import net.md_5.bungee.api.event.ServerSwitchEvent;
import net.md_5.bungee.api.plugin.Listener;
import net.md_5.bungee.api.plugin.Plugin;
import net.md_5.bungee.event.EventHandler;

/**
 * 代理端事件监听（无死亡事件，不发 {@code death}）：
 *
 * <ul>
 *   <li>{@link ChatEvent}：过滤已取消事件与 {@code /} 命令，仅转发 {@link ProxiedPlayer} 发言并附带子服名；</li>
 *   <li>{@link PostLoginEvent}：上报 {@code join} 并推送 status 快照（{@code tps = 0.0} + 在线数 + JVM uptime）；</li>
 *   <li>{@link ServerSwitchEvent}：非首次连接时上报 {@code server_switch}，避免切服产生误导性进退服刷屏；</li>
 *   <li>{@link PlayerDisconnectEvent}：上报 {@code leave}（附带子服名）并按 {@link StatusCounts#countExcluding} 推送退出后真实在线数。</li>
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
        relay.gameChat(player.getName(), message, currentServerName(player));
    }

    @EventHandler
    public void onPostLogin(PostLoginEvent event) {
        ProxiedPlayer player = event.getPlayer();
        relay.playerJoin(player.getName(), currentServerName(player));
        relay.pushStatus(statusSnapshot());
    }

    @EventHandler
    public void onServerSwitch(ServerSwitchEvent event) {
        ServerInfo from = event.getFrom();
        if (from == null) {
            return;
        }
        ProxiedPlayer player = event.getPlayer();
        String fromServer = from.getName();
        String toServer = currentServerName(player);
        if (fromServer != null && toServer != null && !fromServer.equals(toServer)) {
            relay.serverSwitch(player.getName(), fromServer, toServer);
        }
    }

    @EventHandler
    public void onDisconnect(PlayerDisconnectEvent event) {
        ProxiedPlayer player = event.getPlayer();
        relay.playerLeave(player.getName(), currentServerName(player));
        relay.pushStatus(statusSnapshotAfterDisconnect(player.getUniqueId()));
    }

    private static String currentServerName(ProxiedPlayer player) {
        Server server = player.getServer();
        if (server == null || server.getInfo() == null) {
            return null;
        }
        String name = server.getInfo().getName();
        return name != null && !name.isEmpty() ? name : null;
    }

    static StatusBody captureStatus(Plugin plugin) {
        Collection<ProxiedPlayer> online = plugin.getProxy().getPlayers();
        List<String> playerNames = new ArrayList<>(online.size());
        for (ProxiedPlayer player : online) {
            String name = player.getName();
            if (name != null && !name.isEmpty()) {
                playerNames.add(name);
            }
        }
        return new StatusBody(0.0, playerNames.size(), BridgeRuntime.uptimeSeconds(), playerNames);
    }

    private StatusBody statusSnapshot() {
        return captureStatus(plugin);
    }

    private StatusBody statusSnapshotAfterDisconnect(UUID leavingId) {
        Collection<ProxiedPlayer> online = plugin.getProxy().getPlayers();
        List<UUID> onlineIds = new ArrayList<>(online.size());
        List<String> playerNames = new ArrayList<>(online.size());
        for (ProxiedPlayer player : online) {
            onlineIds.add(player.getUniqueId());
            if (!leavingId.equals(player.getUniqueId())) {
                String name = player.getName();
                if (name != null && !name.isEmpty()) {
                    playerNames.add(name);
                }
            }
        }
        return new StatusBody(
                0.0, StatusCounts.countExcluding(onlineIds, leavingId), BridgeRuntime.uptimeSeconds(), playerNames);
    }
}
