// Velocity 3.x 事件桥接：玩家聊天 / 进服 / 退服 + status 快照（代理端无死亡事件）
package com.kurobridge.pure.velocity;

import com.kurobridge.pure.core.business.BridgeRelay;
import com.kurobridge.pure.core.business.BridgeRuntime;
import com.kurobridge.pure.core.protocol.message.StatusBody;
import com.kurobridge.pure.core.server.StatusCounts;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.connection.DisconnectEvent;
import com.velocitypowered.api.event.connection.PostLoginEvent;
import com.velocitypowered.api.event.player.PlayerChatEvent;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import java.util.List;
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
        relay.gameChat(event.getPlayer().getUsername(), message);
    }

    @Subscribe
    public void onPostLogin(PostLoginEvent event) {
        relay.playerJoin(event.getPlayer().getUsername());
        relay.pushStatus(statusSnapshot());
    }

    @Subscribe
    public void onDisconnect(DisconnectEvent event) {
        if (event.getLoginStatus() != DisconnectEvent.LoginStatus.SUCCESSFUL_LOGIN) {
            return;
        }
        relay.playerLeave(event.getPlayer().getUsername());
        relay.pushStatus(statusSnapshotAfterDisconnect(event.getPlayer().getUniqueId()));
    }

    private StatusBody statusSnapshot() {
        return new StatusBody(0.0, proxy.getPlayerCount(), BridgeRuntime.uptimeSeconds());
    }

    private StatusBody statusSnapshotAfterDisconnect(UUID leavingId) {
        List<UUID> onlineIds =
                proxy.getAllPlayers().stream().map(Player::getUniqueId).toList();
        return new StatusBody(0.0, StatusCounts.countExcluding(onlineIds, leavingId), BridgeRuntime.uptimeSeconds());
    }
}
