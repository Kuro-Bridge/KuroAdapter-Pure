package com.kurobridge.pure.bungee;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.kurobridge.pure.core.protocol.message.StatusBody;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import net.md_5.bungee.api.chat.TextComponent;
import net.md_5.bungee.api.config.ServerInfo;
import net.md_5.bungee.api.connection.ProxiedPlayer;
import net.md_5.bungee.api.event.PlayerDisconnectEvent;
import net.md_5.bungee.api.event.PostLoginEvent;
import net.md_5.bungee.api.event.ServerKickEvent;
import org.junit.jupiter.api.Test;

final class BungeeEventListenerTest {

    private static final class RecordingRelay implements BungeeEventListener.RelaySink {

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
    void serverKickSuppressesLeaveWithinWindowAndStillUpdatesStatus() {
        BungeeTestSupport.StubCommandSender console = new BungeeTestSupport.StubCommandSender("CONSOLE", Set.of("*"));
        BungeeTestSupport.StubProxyServer proxy = new BungeeTestSupport.StubProxyServer(console);
        RecordingRelay relay = new RecordingRelay();
        AtomicLong clock = new AtomicLong(1_000L);
        BungeeEventListener listener = new BungeeEventListener(proxy, relay, clock::get);

        UUID steveId = UUID.randomUUID();
        ProxiedPlayer steve = BungeeTestSupport.player(steveId, "Steve", "lobby");
        ProxiedPlayer alex = BungeeTestSupport.player(UUID.randomUUID(), "Alex", "survival");
        proxy.onlinePlayers.add(steve);
        proxy.onlinePlayers.add(alex);

        listener.onPostLogin(new PostLoginEvent(steve));

        ServerInfo lobby = BungeeTestSupport.serverInfo("lobby");
        ServerKickEvent kickEvent =
                new ServerKickEvent(steve, lobby, new TextComponent("§cAFK 踢出"), null, ServerKickEvent.State.CONNECTED);
        listener.onServerKick(kickEvent);

        clock.set(1_500L);
        listener.onDisconnect(new PlayerDisconnectEvent(steve));

        assertEquals(List.of("join:Steve:lobby", "kick:Steve:AFK 踢出:lobby"), relay.events);
        assertEquals(2, relay.statuses.size());
        assertEquals(1, relay.statuses.get(1).onlinePlayers());
        assertEquals(List.of("Alex"), relay.statuses.get(1).players());
    }

    @Test
    void cancelledFallbackKickDoesNotEmitKickOrSuppressLeave() {
        BungeeTestSupport.StubCommandSender console = new BungeeTestSupport.StubCommandSender("CONSOLE", Set.of("*"));
        BungeeTestSupport.StubProxyServer proxy = new BungeeTestSupport.StubProxyServer(console);
        RecordingRelay relay = new RecordingRelay();
        AtomicLong clock = new AtomicLong(1_000L);
        BungeeEventListener listener = new BungeeEventListener(proxy, relay, clock::get);

        ProxiedPlayer steve = BungeeTestSupport.player(UUID.randomUUID(), "Steve", "survival");
        proxy.onlinePlayers.add(steve);
        listener.onPostLogin(new PostLoginEvent(steve));

        ServerKickEvent fallbackRedirect = new ServerKickEvent(
                steve,
                BungeeTestSupport.serverInfo("survival"),
                new TextComponent("Server restarting"),
                BungeeTestSupport.serverInfo("lobby"),
                ServerKickEvent.State.CONNECTED);
        fallbackRedirect.setCancelled(true);
        listener.onServerKick(fallbackRedirect);

        listener.onDisconnect(new PlayerDisconnectEvent(steve));

        assertEquals(List.of("join:Steve:survival", "leave:Steve:survival"), relay.events);
    }

    @Test
    void kickEmitsLeaveWhenSuppressionDisabledOrWindowExpiredOrNotLoggedInIgnored() {
        BungeeTestSupport.StubCommandSender console = new BungeeTestSupport.StubCommandSender("CONSOLE", Set.of("*"));
        BungeeTestSupport.StubProxyServer proxy = new BungeeTestSupport.StubProxyServer(console);
        RecordingRelay relay = new RecordingRelay();
        AtomicLong clock = new AtomicLong(1_000L);
        BungeeEventListener listener = new BungeeEventListener(proxy, relay, clock::get);

        // Not logged in -> kick ignored
        ProxiedPlayer stranger = BungeeTestSupport.player(UUID.randomUUID(), "Stranger", "lobby");
        listener.onServerKick(new ServerKickEvent(
                stranger,
                BungeeTestSupport.serverInfo("lobby"),
                new TextComponent("nope"),
                null,
                ServerKickEvent.State.CONNECTING));
        assertEquals(List.of(), relay.events);

        // Window expired (> 5000ms) -> leave still emitted
        ProxiedPlayer steve = BungeeTestSupport.player(UUID.randomUUID(), "Steve", "lobby");
        proxy.onlinePlayers.add(steve);
        listener.onPostLogin(new PostLoginEvent(steve));
        listener.onServerKick(new ServerKickEvent(
                steve,
                BungeeTestSupport.serverInfo("lobby"),
                new TextComponent("kicked"),
                null,
                ServerKickEvent.State.CONNECTED));
        clock.set(7_000L);
        listener.onDisconnect(new PlayerDisconnectEvent(steve));

        // suppressLeaveOnKick = false -> leave emitted even within window
        relay.suppressLeaveOnKick.set(false);
        ProxiedPlayer alex = BungeeTestSupport.player(UUID.randomUUID(), "Alex", "lobby");
        listener.onPostLogin(new PostLoginEvent(alex));
        listener.onServerKick(new ServerKickEvent(
                alex,
                BungeeTestSupport.serverInfo("lobby"),
                new TextComponent("kicked2"),
                null,
                ServerKickEvent.State.CONNECTED));
        clock.set(7_100L);
        listener.onDisconnect(new PlayerDisconnectEvent(alex));

        assertEquals(
                List.of(
                        "join:Steve:lobby",
                        "kick:Steve:kicked:lobby",
                        "leave:Steve:lobby",
                        "join:Alex:lobby",
                        "kick:Alex:kicked2:lobby",
                        "leave:Alex:lobby"),
                relay.events);
    }
}
