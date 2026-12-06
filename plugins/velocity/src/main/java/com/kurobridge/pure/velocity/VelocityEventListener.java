// Velocity 3.x 事件桥接：玩家聊天 / 进服 / 跨服切换 / 退服 + status 快照（代理端无死亡事件）
package com.kurobridge.pure.velocity;

import com.kurobridge.pure.core.business.BridgeRelay;
import com.kurobridge.pure.core.business.BridgeRuntime;
import com.kurobridge.pure.core.protocol.message.StatusBody;
import com.kurobridge.pure.core.server.StatusCounts;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.connection.DisconnectEvent;
import com.velocitypowered.api.event.connection.PostLoginEvent;
import com.velocitypowered.api.event.player.PlayerChatEvent;
import com.velocitypowered.api.event.player.ServerConnectedEvent;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.proxy.server.RegisteredServer;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

final class VelocityEventListener {

    private final ProxyServer proxy;
    private final BridgeRelay relay;

    VelocityEventListener(ProxyServer proxy, BridgeRelay relay) {
        this.proxy = proxy;
        this.relay = relay;
    }

    @Subscribe
    public void onPlayerChat(PlayerChatEvent event) {
        if (!event.getResult().isAllowed()) {
            return;
        }
        String message = event.getMessage();
        if (message == null || message.startsWith("/")) {
            return;
        }
        Player player = event.getPlayer();
        relay.gameChat(player.getUsername(), message, currentServerName(player));
    }

    @Subscribe
    public void onPostLogin(PostLoginEvent event) {
        Player player = event.getPlayer();
        relay.playerJoin(player.getUsername(), currentServerName(player));
        relay.pushStatus(statusSnapshot());
    }

    @Subscribe
    public void onServerConnected(ServerConnectedEvent event) {
        Optional<RegisteredServer> previous = event.getPreviousServer();
        if (!previous.isPresent()) {
            return;
        }
        String fromServer = previous.get().getServerInfo().getName();
        String toServer = event.getServer().getServerInfo().getName();
        if (fromServer != null && toServer != null && !fromServer.equals(toServer)) {
            relay.serverSwitch(event.getPlayer().getUsername(), fromServer, toServer);
        }
    }

    @Subscribe
    public void onDisconnect(DisconnectEvent event) {
        if (event.getLoginStatus() != DisconnectEvent.LoginStatus.SUCCESSFUL_LOGIN) {
            return;
        }
        Player player = event.getPlayer();
        relay.playerLeave(player.getUsername(), currentServerName(player));
        relay.pushStatus(statusSnapshotAfterDisconnect(player.getUniqueId()));
    }

    private static String currentServerName(Player player) {
        return player.getCurrentServer()
                .map(connection -> connection.getServerInfo().getName())
                .filter(name -> name != null && !name.isEmpty())
                .orElse(null);
    }

    static StatusBody captureStatus(ProxyServer proxy) {
        Collection<Player> online = proxy.getAllPlayers();
        List<String> playerNames = new ArrayList<>(online.size());
        for (Player player : online) {
            String name = player.getUsername();
            if (name != null && !name.isEmpty()) {
                playerNames.add(name);
            }
        }
        return new StatusBody(0.0, playerNames.size(), BridgeRuntime.uptimeSeconds(), playerNames);
    }

    private StatusBody statusSnapshot() {
        return captureStatus(proxy);
    }

    private StatusBody statusSnapshotAfterDisconnect(UUID leavingId) {
        Collection<Player> online = proxy.getAllPlayers();
        List<UUID> onlineIds = new ArrayList<>(online.size());
        List<String> playerNames = new ArrayList<>(online.size());
        for (Player player : online) {
            onlineIds.add(player.getUniqueId());
            if (!leavingId.equals(player.getUniqueId())) {
                String name = player.getUsername();
                if (name != null && !name.isEmpty()) {
                    playerNames.add(name);
                }
            }
        }
        return new StatusBody(
                0.0, StatusCounts.countExcluding(onlineIds, leavingId), BridgeRuntime.uptimeSeconds(), playerNames);
    }
}
