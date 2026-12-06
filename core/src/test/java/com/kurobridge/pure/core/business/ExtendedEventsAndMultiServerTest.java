package com.kurobridge.pure.core.business;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kurobridge.pure.core.protocol.Frame;
import com.kurobridge.pure.core.protocol.FrameCodec;
import com.kurobridge.pure.core.protocol.FrameValidationException;
import com.kurobridge.pure.core.protocol.Frames;
import com.kurobridge.pure.core.protocol.OutboundFrames;
import com.kurobridge.pure.core.protocol.message.AdvancementBody;
import com.kurobridge.pure.core.protocol.message.BanBody;
import com.kurobridge.pure.core.protocol.message.BroadcastBody;
import com.kurobridge.pure.core.protocol.message.CommandResultBody;
import com.kurobridge.pure.core.protocol.message.DeathBody;
import com.kurobridge.pure.core.protocol.message.GameChatBody;
import com.kurobridge.pure.core.protocol.message.JoinBody;
import com.kurobridge.pure.core.protocol.message.KickBody;
import com.kurobridge.pure.core.protocol.message.LeaveBody;
import com.kurobridge.pure.core.protocol.message.ServerSwitchBody;
import com.kurobridge.pure.core.protocol.message.StatusBody;
import com.kurobridge.pure.core.server.KbLogger;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;

final class ExtendedEventsAndMultiServerTest {

    private static final KbLogger NOOP_LOGGER = new KbLogger() {
        @Override
        public void debug(String message) {}

        @Override
        public void info(String message) {}

        @Override
        public void warn(String message) {}

        @Override
        public void error(String message, Throwable error) {}
    };

    @Test
    void extendedOutboundFramesRoundtripWithMultiServerFields() {
        AdvancementBody adv = new AdvancementBody(
                "100", "Steve", "minecraft:story/mine_diamond", "Diamonds!", "task", "survival-1", "survival");
        Frame advFrame = FrameCodec.parseWire(FrameCodec.encode(Frames.advancement(adv)));
        assertEquals(adv, OutboundFrames.advancement(advFrame));

        KickBody kick = new KickBody("100", "Griefer", "AFK", "Console", "survival-1", null);
        Frame kickFrame = FrameCodec.parseWire(FrameCodec.encode(Frames.kick(kick)));
        assertEquals(kick, OutboundFrames.kick(kickFrame));

        BanBody ban = new BanBody("100", "Cheater", "Hacking", "Admin", "survival-1", null);
        Frame banFrame = FrameCodec.parseWire(FrameCodec.encode(Frames.ban(ban)));
        assertEquals(ban, OutboundFrames.ban(banFrame));

        BroadcastBody broadcast = new BroadcastBody("100", "TPS low alert", "tps_monitor", "warn", "survival-1", null);
        Frame broadcastFrame = FrameCodec.parseWire(FrameCodec.encode(Frames.broadcast(broadcast)));
        assertEquals(broadcast, OutboundFrames.broadcast(broadcastFrame));

        ServerSwitchBody sw = new ServerSwitchBody("100", "Alex", "lobby", "survival", "proxy-1", "survival");
        Frame swFrame = FrameCodec.parseWire(FrameCodec.encode(Frames.serverSwitch(sw)));
        assertEquals(sw, OutboundFrames.serverSwitch(swFrame));

        GameChatBody chat = new GameChatBody("100", "Steve", "hello", "proxy-1", "survival");
        assertEquals(chat, OutboundFrames.gameChat(FrameCodec.parseWire(FrameCodec.encode(Frames.gameChat(chat)))));

        JoinBody join = new JoinBody("100", "Steve", "proxy-1", "lobby");
        assertEquals(join, OutboundFrames.join(FrameCodec.parseWire(FrameCodec.encode(Frames.join(join)))));

        LeaveBody leave = new LeaveBody("100", "Steve", "proxy-1", "lobby");
        assertEquals(leave, OutboundFrames.leave(FrameCodec.parseWire(FrameCodec.encode(Frames.leave(leave)))));

        DeathBody death = new DeathBody("100", "Steve", "fell", "survival-1", null);
        assertEquals(death, OutboundFrames.death(FrameCodec.parseWire(FrameCodec.encode(Frames.death(death)))));

        StatusBody status = new StatusBody(19.5, 2, 100L, List.of("Steve", "Alex"), "survival-1", "survival");
        assertEquals(status, OutboundFrames.status(FrameCodec.parseWire(FrameCodec.encode(Frames.status(status)))));
    }

    @Test
    void outboundValidationRejectsInvalidFrameTypeAndBroadcastLevel() {
        Frame badAdv = FrameCodec.parseWire(
                "{\"header\":{\"type\":\"advancement\"},\"body\":{\"channel\":\"100\",\"playerName\":\"Steve\","
                        + "\"advancementKey\":\"minecraft:a\",\"title\":\"A\",\"frameType\":\"invalid\"}}");
        assertThrows(FrameValidationException.class, () -> OutboundFrames.validate(badAdv));

        Frame badBroadcast = FrameCodec.parseWire(
                "{\"header\":{\"type\":\"broadcast\"},\"body\":{\"channel\":\"100\",\"content\":\"hi\","
                        + "\"level\":\"debug\"}}");
        assertThrows(FrameValidationException.class, () -> OutboundFrames.validate(badBroadcast));
    }

    @Test
    void tpsAlertMonitorTriggersAfterDurationAndRespectsRecoveryAndCooldown() {
        TpsAlertMonitor monitor = new TpsAlertMonitor(new PureConfig.TpsAlertConfig(true, 15.0, 30, 120));

        // Healthy TPS or 0.0 (proxy) never triggers
        assertNull(monitor.check(20.0, 0L));
        assertNull(monitor.check(0.0, 5_000L));

        // Drops below threshold at t=10s
        assertNull(monitor.check(12.5, 10_000L));
        // Still below at t=35s (25s elapsed < 30s)
        assertNull(monitor.check(12.0, 35_000L));
        // Still below at t=40s (30s elapsed >= 30s) -> triggers alert!
        String firstAlert = monitor.check(11.8, 40_000L);
        assertNotNull(firstAlert);
        assertTrue(firstAlert.contains("11.8"));
        assertTrue(firstAlert.contains("15.0"));

        // Within cooldown (t=100s, only 60s since alert < 120s) -> suppressed
        assertNull(monitor.check(11.5, 100_000L));

        // Recovers at t=110s -> resets low timer
        assertNull(monitor.check(19.5, 110_000L));

        // Drops again at t=170s (cooldown expired, but new low duration just started)
        assertNull(monitor.check(13.0, 170_000L));
        // After 30s at t=200s -> triggers second alert
        String secondAlert = monitor.check(12.2, 200_000L);
        assertNotNull(secondAlert);
    }

    @Test
    void configLoaderParsesExtendedForwardAndTpsAlertConfig() {
        String json =
                """
                {
                  "channels": ["100"],
                  "token": "secret",
                  "forward": {
                    "suppressLeaveOnKick": false,
                    "events": {
                      "advancement": false,
                      "kick": true,
                      "ban": true,
                      "broadcast": true,
                      "server_switch": false
                    }
                  },
                  "status": {
                    "intervalSeconds": 30,
                    "liveQuery": true,
                    "tpsAlert": {
                      "enabled": true,
                      "threshold": 16.5,
                      "durationSeconds": 45,
                      "cooldownSeconds": 180
                    }
                  }
                }
                """;
        PureConfig cfg = ConfigLoader.parse(json);
        assertFalse(cfg.forward().suppressLeaveOnKick());
        assertFalse(cfg.forward().isEventEnabled("advancement"));
        assertTrue(cfg.forward().isEventEnabled("kick"));
        assertTrue(cfg.forward().isEventEnabled("ban"));
        assertTrue(cfg.forward().isEventEnabled("broadcast"));
        assertFalse(cfg.forward().isEventEnabled("server_switch"));

        assertTrue(cfg.status().tpsAlert().enabled());
        assertEquals(16.5, cfg.status().tpsAlert().threshold());
        assertEquals(45, cfg.status().tpsAlert().durationSeconds());
        assertEquals(180, cfg.status().tpsAlert().cooldownSeconds());

        // Invalid threshold rejected
        assertThrows(
                ConfigException.class,
                () -> ConfigLoader.parse(
                        "{\"channels\":[],\"status\":{\"tpsAlert\":{\"enabled\":true,\"threshold\":25.0}}}"));
        assertThrows(
                ConfigException.class,
                () -> ConfigLoader.parse(
                        "{\"channels\":[],\"status\":{\"tpsAlert\":{\"enabled\":true,\"durationSeconds\":0}}}"));
    }

    @Test
    void relayInjectsServerIdAndRespectsSuppressLeaveOnKick() {
        ForwardRules rules = ForwardRules.fromConfig(
                new PureConfig.ForwardConfig(true, true, Map.of("advancement", false), List.of(), List.of(), false));
        BridgeRelay relay = new BridgeRelay(
                new ConfigBindingStore(List.of("100")),
                rules,
                new AdminTable(List.of()),
                msg -> {},
                cmd -> CompletableFuture.completedFuture(CommandResultBody.success(List.of())),
                NOOP_LOGGER);
        relay.setServerId("survival-1");

        assertEquals("survival-1", relay.serverId());
        assertFalse(relay.suppressLeaveOnKick());

        StatusBody raw = new StatusBody(20.0, 1, 10L, List.of("Steve"));
        relay.pushStatus(raw);
        assertEquals("survival-1", relay.latestStatus().orElseThrow().serverId());
    }
}
