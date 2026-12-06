package com.kurobridge.pure.velocity;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.kurobridge.pure.core.protocol.message.StatusBody;
import com.velocitypowered.api.event.connection.DisconnectEvent;
import com.velocitypowered.api.event.connection.PostLoginEvent;
import com.velocitypowered.api.event.player.KickedFromServerEvent;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.proxy.server.RegisteredServer;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import net.kyori.adventure.text.Component;
import org.junit.jupiter.api.Test;

final class VelocityEventListenerTest {

    private static final class RecordingRelay implements VelocityEventListener.RelaySink {

        final List<String> events = new ArrayList<>();
        final List<StatusBody> statuses = new ArrayList<>();
        final AtomicBoolean suppressLeaveOnKick = new AtomicBoolean(true);

        @Override
        public void gameChat(String playerName, String content, String serverName) {
            events.add("chat:" + playerName + ":" + content + ":" + serverName);
        }

        @Override
        public void playerJoin(String playerName, String serverName) {
            events.add("join:" + playerName + ":" + serverName);
        }

        @Override
        public void playerLeave(String playerName, String serverName) {
            events.add("leave:" + playerName + ":" + serverName);
        }

        @Override
        public void playerKick(String playerName, String reason, String operator, String serverName) {
            events.add("kick:" + playerName + ":" + reason + ":" + serverName);
        }

        @Override
        public void serverSwitch(String playerName, String fromServer, String toServer) {
            events.add("switch:" + playerName + ":" + fromServer + "->" + toServer);
        }

        @Override
        public void pushStatus(StatusBody snapshot) {
            statuses.add(snapshot);
        }

        @Override
        public boolean suppressLeaveOnKick() {
            return suppressLeaveOnKick.get();
        }
    }

    @Test
    void disconnectKickResultEmitsKickSuppressesLeaveWithinWindowAndUpdatesStatus() {
        Player steve = VelocityTestStubs.player(UUID.randomUUID(), "Steve", "survival", Set.of(), null);
        Player alex = VelocityTestStubs.player(UUID.randomUUID(), "Alex", "lobby", Set.of(), null);
        ProxyServer proxy = VelocityTestStubs.proxyServer(
                List.of(steve, alex), false, (s, c) -> CompletableFuture.completedFuture(false));
        RecordingRelay relay = new RecordingRelay();
        AtomicLong clock = new AtomicLong(1_000L);
        VelocityEventListener listener = new VelocityEventListener(proxy, relay, clock::get);

        listener.onPostLogin(new PostLoginEvent(steve));

        RegisteredServer survival = VelocityTestStubs.registeredServer("survival");
        KickedFromServerEvent kickEvent = new KickedFromServerEvent(
                steve,
                survival,
                Component.text("Server kick fallback"),
                false,
                KickedFromServerEvent.DisconnectPlayer.create(Component.text("AFK 踢出")));
        listener.onKickedFromServer(kickEvent);

        clock.set(1_500L);
        listener.onDisconnect(new DisconnectEvent(steve, DisconnectEvent.LoginStatus.SUCCESSFUL_LOGIN));

        assertEquals(List.of("join:Steve:survival", "kick:Steve:AFK 踢出:survival"), relay.events);
        assertEquals(2, relay.statuses.size());
        assertEquals(1, relay.statuses.get(1).onlinePlayers());
        assertEquals(List.of("Alex"), relay.statuses.get(1).players());
    }

    @Test
    void redirectFallbackResultDoesNotEmitKickOrSuppressLeave() {
        Player steve = VelocityTestStubs.player(UUID.randomUUID(), "Steve", "survival", Set.of(), null);
        ProxyServer proxy = VelocityTestStubs.proxyServer(
                List.of(steve), false, (s, c) -> CompletableFuture.completedFuture(false));
        RecordingRelay relay = new RecordingRelay();
        AtomicLong clock = new AtomicLong(1_000L);
        VelocityEventListener listener = new VelocityEventListener(proxy, relay, clock::get);

        listener.onPostLogin(new PostLoginEvent(steve));

        RegisteredServer survival = VelocityTestStubs.registeredServer("survival");
        RegisteredServer lobby = VelocityTestStubs.registeredServer("lobby");
        KickedFromServerEvent redirectEvent = new KickedFromServerEvent(
                steve,
                survival,
                Component.text("Server restarting"),
                false,
                KickedFromServerEvent.RedirectPlayer.create(lobby, Component.text("Moved to lobby")));
        listener.onKickedFromServer(redirectEvent);

        listener.onDisconnect(new DisconnectEvent(steve, DisconnectEvent.LoginStatus.SUCCESSFUL_LOGIN));

        assertEquals(List.of("join:Steve:survival", "leave:Steve:survival"), relay.events);
    }

    @Test
    void reasonFallbackWindowExpiryAndNotLoggedInAreHandled() {
        Player stranger = VelocityTestStubs.player(UUID.randomUUID(), "Stranger", "lobby", Set.of(), null);
        Player steve = VelocityTestStubs.player(UUID.randomUUID(), "Steve", "lobby", Set.of(), null);
        ProxyServer proxy = VelocityTestStubs.proxyServer(
                List.of(steve), false, (s, c) -> CompletableFuture.completedFuture(false));
        RecordingRelay relay = new RecordingRelay();
        AtomicLong clock = new AtomicLong(1_000L);
        VelocityEventListener listener = new VelocityEventListener(proxy, relay, clock::get);

        RegisteredServer lobby = VelocityTestStubs.registeredServer("lobby");
        listener.onKickedFromServer(new KickedFromServerEvent(
                stranger,
                lobby,
                Component.text("denied"),
                true,
                KickedFromServerEvent.DisconnectPlayer.create(Component.text("denied"))));
        assertEquals(List.of(), relay.events);

        // Empty DisconnectPlayer reason falls back to serverKickReason; expired > 5s emits leave
        listener.onPostLogin(new PostLoginEvent(steve));
        listener.onKickedFromServer(new KickedFromServerEvent(
                steve,
                lobby,
                Component.text("Origin reason"),
                false,
                KickedFromServerEvent.DisconnectPlayer.create(Component.empty())));
        clock.set(7_000L);
        listener.onDisconnect(new DisconnectEvent(steve, DisconnectEvent.LoginStatus.SUCCESSFUL_LOGIN));

        // suppressLeaveOnKick = false emits leave even within 5s
        relay.suppressLeaveOnKick.set(false);
        Player alex = VelocityTestStubs.player(UUID.randomUUID(), "Alex", "lobby", Set.of(), null);
        listener.onPostLogin(new PostLoginEvent(alex));
        listener.onKickedFromServer(new KickedFromServerEvent(
                alex,
                lobby,
                null,
                false,
                KickedFromServerEvent.DisconnectPlayer.create(Component.text("Direct disconnect"))));
        clock.set(7_100L);
        listener.onDisconnect(new DisconnectEvent(alex, DisconnectEvent.LoginStatus.SUCCESSFUL_LOGIN));

        assertEquals(
                List.of(
                        "join:Steve:lobby",
                        "kick:Steve:Origin reason:lobby",
                        "leave:Steve:lobby",
                        "join:Alex:lobby",
                        "kick:Alex:Direct disconnect:lobby",
                        "leave:Alex:lobby"),
                relay.events);
    }
}
