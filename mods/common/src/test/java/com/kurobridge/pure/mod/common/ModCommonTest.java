// :common 单元测试：文本清洗、命令输出收集、跨版本反射 Compat、ModBridge 生命周期与热重载
package com.kurobridge.pure.mod.common;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kurobridge.pure.core.business.WhitelistGateway;
import com.kurobridge.pure.core.protocol.Frame;
import com.kurobridge.pure.core.protocol.FrameCodec;
import com.kurobridge.pure.core.protocol.OutboundFrames;
import com.kurobridge.pure.core.protocol.ProtocolVersions;
import com.kurobridge.pure.core.protocol.message.AdvancementBody;
import com.kurobridge.pure.core.protocol.message.BanBody;
import com.kurobridge.pure.core.protocol.message.BroadcastBody;
import com.kurobridge.pure.core.protocol.message.CommandResultBody;
import com.kurobridge.pure.core.protocol.message.JoinBody;
import com.kurobridge.pure.core.protocol.message.KickBody;
import com.kurobridge.pure.core.protocol.message.LeaveBody;
import com.kurobridge.pure.core.protocol.message.QueryResultBody;
import com.kurobridge.pure.core.protocol.message.StatusBody;
import com.kurobridge.pure.core.server.KbLogger;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class ModCommonTest {

    @Test
    void textFormatStripsLegacyColorCodesAndHandlesNull() {
        assertEquals("", TextFormat.stripLegacyColors(null));
        assertEquals("", TextFormat.stripLegacyColors(""));
        assertEquals(
                "Steve fell from a high place",
                TextFormat.cleanDeathMessage("\u00a7cSteve \u00a7rfell from a \u00a7lhigh place"));
        assertEquals("Hex", TextFormat.stripLegacyColors("\u00a7x\u00a7f\u00a7F\u00a70\u00a70\u00a7a\u00a7AHex"));
        assertEquals("", TextFormat.cleanDeathMessage(null));
    }

    @Test
    void commandOutputCollectorSplitsLinesAndStripsColors() {
        CommandOutputCollector collector = new CommandOutputCollector();
        collector.accept(null);
        collector.accept("\u00a7aThere are 2 players online:\r\n\u00a7eAlex, Steve\n\n");
        collector.accept("Done");

        assertEquals(List.of("There are 2 players online:", "Alex, Steve", "Done"), collector.lines());
    }

    @Test
    void cloneCommandSourceStackSupportsLegacyIntAndModernPermissionSetShapes() {
        FakeCommandSource originalSource = new FakeCommandSource("server");
        FakeCommandSource customSource = new FakeCommandSource("collector");

        LegacyStack legacyBase =
                new LegacyStack(originalSource, "pos", "rot", "world", 4, "Server", "Display", "mc", null);
        LegacyStack legacyCloned =
                ReflectiveCompat.cloneCommandSourceStack(legacyBase, FakeCommandSource.class, customSource);
        assertSame(customSource, legacyCloned.source);
        assertEquals(4, legacyCloned.permissionLevel);
        assertEquals("Server", legacyCloned.textName);
        assertNull(legacyCloned.entity);

        FakePermissionSet perms = new FakePermissionSet(true);
        ModernStack modernBase =
                new ModernStack(originalSource, "pos", "rot", "world", perms, "Server", "Display", "mc", null);
        ModernStack modernCloned =
                ReflectiveCompat.cloneCommandSourceStack(modernBase, FakeCommandSource.class, customSource);
        assertSame(customSource, modernCloned.source);
        assertSame(perms, modernCloned.permissions);
        assertEquals("Server", modernCloned.textName);
        assertNull(modernCloned.entity);
    }

    @Test
    void extractGameProfileNameSupportsPreAndPost1219Authlib() {
        assertEquals("Alex", ReflectiveCompat.extractGameProfileName(new LegacyProfile("Alex")));
        assertEquals("Steve", ReflectiveCompat.extractGameProfileName(new ModernProfile("Steve")));
        assertEquals("", ReflectiveCompat.extractGameProfileName(null));
    }

    @Test
    void extractProfileUuidSupportsPreAndPost1219Shapes() {
        UUID legacyId = UUID.randomUUID();
        UUID modernId = UUID.randomUUID();
        assertEquals(legacyId, ReflectiveCompat.extractProfileUuid(new LegacyUuidProfile(legacyId, "Alex")));
        assertEquals(modernId, ReflectiveCompat.extractProfileUuid(new ModernUuidProfile(modernId, "Steve")));
        assertEquals(
                legacyId,
                ReflectiveCompat.extractStoredUserUuid(
                        new FakeSubStoredUserEntry(new LegacyUuidProfile(legacyId, "Alex"))));
        assertEquals(
                modernId,
                ReflectiveCompat.extractStoredUserUuid(
                        new PublicStoredUserEntry(new ModernUuidProfile(modernId, "Steve"))));
        assertNull(ReflectiveCompat.extractProfileUuid(null));
        assertNull(ReflectiveCompat.extractStoredUserUuid(null));
    }

    @Test
    void modWhitelistGatewayValidatesNamesAndDelegatesConsoleCommands(@TempDir Path tempDir) {
        List<String> executed = new ArrayList<>();
        FakePlatform platform = new FakePlatform(tempDir, Map.of()) {
            @Override
            public CommandResultBody executeConsoleCommand(String command) {
                executed.add(command);
                if ("whitelist list".equals(command)) {
                    return CommandResultBody.success(List.of("There are 2 whitelisted player(s): Alex, Steve"));
                }
                if (command.contains("FailPlayer")) {
                    return CommandResultBody.failure("whitelist failed");
                }
                return CommandResultBody.success(List.of("Added"));
            }
        };

        WhitelistGateway gateway = platform.whitelistGateway();
        assertTrue(gateway instanceof ModWhitelistGateway);

        assertEquals(
                List.of("There are 2 whitelisted player(s): Alex, Steve"),
                gateway.list().join());
        gateway.add("  Steve ").join();
        gateway.remove("Alex").join();
        assertEquals(List.of("whitelist list", "whitelist add Steve", "whitelist remove Alex"), executed);

        for (String badName : List.of("", "   ", "Steve Alex", "Ste\nve", "Ste\u0007ve")) {
            CompletionException ex = org.junit.jupiter.api.Assertions.assertThrows(
                    CompletionException.class, () -> gateway.add(badName).join());
            assertTrue(ex.getCause() instanceof IllegalArgumentException);
        }
        CompletionException nullEx = org.junit.jupiter.api.Assertions.assertThrows(
                CompletionException.class, () -> gateway.remove(null).join());
        assertTrue(nullEx.getCause() instanceof IllegalArgumentException);

        CompletionException failedCmd = org.junit.jupiter.api.Assertions.assertThrows(
                CompletionException.class, () -> gateway.add("FailPlayer").join());
        assertTrue(failedCmd.getCause() instanceof IllegalStateException);
    }

    @Test
    void optionalFabricPermissionReturnsEmptyWhenApiAbsent() {
        Optional<Boolean> result =
                ReflectiveCompat.checkOptionalFabricPermission(new Object(), ModBridge.RELOAD_PERMISSION, 2);
        assertTrue(result.isEmpty());
    }

    @Test
    void hasPermissionFallbackAllowsConsoleAndChecksLegacyMethod() {
        assertTrue(ReflectiveCompat.hasPermissionLevelFallback(new Object(), true, 2));
        assertTrue(ReflectiveCompat.hasPermissionLevelFallback(new LegacyPermStack(2), false, 2));
        assertFalse(ReflectiveCompat.hasPermissionLevelFallback(new LegacyPermStack(1), false, 2));
    }

    @Test
    void modBridgeStartsReloadsAndStopsCleanly(@TempDir Path tempDir) throws Exception {
        Path configDir = tempDir.resolve(ModBridge.CONFIG_DIR_NAME);
        Files.createDirectories(configDir);
        Files.writeString(
                configDir.resolve("config.jsonc"),
                """
                {
                  "channels": ["10001"],
                  "token": "test-secret-token",
                  "admins": [],
                  "server": { "id": "mod-test" },
                  "ws": { "host": "127.0.0.1" }
                }
                """,
                StandardCharsets.UTF_8);

        UUID steve = UUID.randomUUID();
        UUID alex = UUID.randomUUID();
        FakePlatform platform = new FakePlatform(configDir, List.of(steve, alex));
        ModBridge bridge = new ModBridge(platform);

        bridge.start();
        try {
            assertTrue(bridge.isRunning());
            assertTrue(bridge.boundPort() > 0);

            bridge.onServerTick();
            bridge.onServerTick();
            bridge.onPlayerChat("Steve", "hello");
            bridge.onPlayerJoin("Steve");
            bridge.onPlayerDeath("Steve", "\u00a7cSteve died");
            bridge.onPlayerDeath("Steve", null);
            bridge.onPlayerLeave("Steve", steve);

            List<String> feedback = new ArrayList<>();
            bridge.reload(feedback::add);
            assertTrue(feedback.stream().anyMatch(line -> line.contains("已重载配置")));
        } finally {
            bridge.stop();
        }
        assertFalse(bridge.isRunning());

        List<String> stoppedFeedback = new ArrayList<>();
        bridge.reload(stoppedFeedback::add);
        assertEquals(List.of(ModBridge.NOT_RUNNING_MESSAGE), stoppedFeedback);
    }

    @Test
    void modBridgeSupportsPeriodicStatusLiveQueryAdvancementKickBanAndBroadcast(@TempDir Path tempDir)
            throws Exception {
        Path configDir = tempDir.resolve(ModBridge.CONFIG_DIR_NAME);
        Files.createDirectories(configDir);
        Files.writeString(
                configDir.resolve("config.jsonc"),
                """
                {
                  "channels": ["10001"],
                  "token": "test-secret-token",
                  "admins": [],
                  "server": { "id": "mod-test" },
                  "ws": { "host": "127.0.0.1" },
                  "status": {
                    "intervalSeconds": 1,
                    "liveQuery": true
                  },
                  "forward": {
                    "suppressLeaveOnKick": true
                  }
                }
                """,
                StandardCharsets.UTF_8);

        UUID steve = UUID.randomUUID();
        UUID alex = UUID.randomUUID();
        Map<UUID, String> online = new LinkedHashMap<>();
        online.put(steve, "Steve");
        online.put(alex, "Alex");
        FakePlatform platform = new FakePlatform(configDir, online);
        ModBridge bridge = new ModBridge(platform);

        assertFalse(bridge.broadcast("before start", "console", "info"));

        bridge.start();
        try (TestPeerClient peer = TestPeerClient.connect(bridge.boundPort(), "test-secret-token")) {
            // 1. liveQuery status & players
            String statusQueryId = UUID.randomUUID().toString();
            peer.sendJson(String.format(
                    "{\"header\":{\"type\":\"query\",\"id\":\"%s\"},\"body\":{\"kind\":\"status\"}}", statusQueryId));
            Frame statusQueryFrame =
                    peer.awaitFrame(f -> "query_result".equals(f.type()) && statusQueryId.equals(f.id()), 5);
            QueryResultBody statusQueryResult = OutboundFrames.queryResult(statusQueryFrame);
            assertTrue(statusQueryResult.ok());
            String statusJson = FrameCodec.encode(statusQueryFrame);
            assertTrue(statusJson.contains("\"onlinePlayers\":2"), statusJson);
            assertTrue(statusJson.contains("\"players\":[\"Steve\",\"Alex\"]"), statusJson);

            String playersQueryId = UUID.randomUUID().toString();
            peer.sendJson(String.format(
                    "{\"header\":{\"type\":\"query\",\"id\":\"%s\"},\"body\":{\"kind\":\"players\"}}", playersQueryId));
            Frame playersQueryFrame =
                    peer.awaitFrame(f -> "query_result".equals(f.type()) && playersQueryId.equals(f.id()), 5);
            QueryResultBody playersQueryResult = OutboundFrames.queryResult(playersQueryFrame);
            assertTrue(playersQueryResult.ok());
            String playersJson = FrameCodec.encode(playersQueryFrame);
            assertTrue(playersJson.contains("\"data\":[\"Steve\",\"Alex\"]"), playersJson);

            // 2. Periodic status report (intervalSeconds = 1)
            StatusBody periodicStatus = OutboundFrames.status(peer.awaitFrame(f -> "status".equals(f.type()), 5));
            assertEquals(List.of("Steve", "Alex"), periodicStatus.players());

            // 3. Advancement filtering & forwarding
            bridge.onPlayerAdvancement("Steve", "minecraft:recipes/misc/stick", "Stick", "task");
            bridge.onPlayerAdvancement("Steve", "recipes/building_blocks/oak_planks", "Oak Planks", "task");
            bridge.onPlayerAdvancement("Steve", "minecraft:story/root", null, "task");
            bridge.onPlayerAdvancement("Steve", "minecraft:story/root", "   ", "task");
            bridge.onPlayerAdvancement("Steve", "minecraft:story/mine_diamond", "\u00a7bDiamonds!", "challenge");
            AdvancementBody adv = OutboundFrames.advancement(peer.awaitFrame(f -> "advancement".equals(f.type()), 5));
            assertEquals("Steve", adv.playerName());
            assertEquals("minecraft:story/mine_diamond", adv.advancementKey());
            assertEquals("Diamonds!", adv.title());
            assertEquals("challenge", adv.frameType());
            assertNull(peer.pollFrame(f -> "advancement".equals(f.type()), 150));

            // 4. Kick + suppressLeaveOnKick deduplication (status still excludes leaving UUID)
            bridge.onPlayerKickOrBan("Steve", steve, "\u00a7cKicked for AFK", false);
            KickBody kick = OutboundFrames.kick(peer.awaitFrame(f -> "kick".equals(f.type()), 5));
            assertEquals("Steve", kick.playerName());
            assertEquals("Kicked for AFK", kick.reason());

            peer.drainType("status");
            bridge.onPlayerLeave("Steve", steve);
            StatusBody statusAfterKickLeave = OutboundFrames.status(peer.awaitFrame(f -> "status".equals(f.type()), 5));
            assertEquals(1L, statusAfterKickLeave.onlinePlayers());
            assertEquals(List.of("Alex"), statusAfterKickLeave.players());
            assertNull(peer.pollFrame(f -> "leave".equals(f.type()), 150));

            // 5. Ban + suppressLeaveOnKick deduplication
            bridge.onPlayerKickOrBan("Alex", alex, "\u00a74Banned by admin", true);
            BanBody ban = OutboundFrames.ban(peer.awaitFrame(f -> "ban".equals(f.type()), 5));
            assertEquals("Alex", ban.playerName());
            assertEquals("Banned by admin", ban.reason());
            bridge.onPlayerLeave("Alex", alex);
            assertNull(peer.pollFrame(f -> "leave".equals(f.type()), 150));

            // 6. Rejoin clears recentKicks, so subsequent normal leave emits leave frame
            bridge.onPlayerJoin("Steve", steve);
            JoinBody join = OutboundFrames.join(peer.awaitFrame(f -> "join".equals(f.type()), 5));
            assertEquals("Steve", join.playerName());
            bridge.onPlayerLeave("Steve", steve);
            LeaveBody normalLeave = OutboundFrames.leave(peer.awaitFrame(f -> "leave".equals(f.type()), 5));
            assertEquals("Steve", normalLeave.playerName());

            // 7. Broadcast subcommand entry point
            assertFalse(bridge.broadcast("   ", "Server", "info"));
            assertTrue(bridge.broadcast("Server restarting soon", "Server", "warn"));
            BroadcastBody broadcast = OutboundFrames.broadcast(peer.awaitFrame(f -> "broadcast".equals(f.type()), 5));
            assertEquals("Server restarting soon", broadcast.content());
            assertEquals("Server", broadcast.source());
            assertEquals("warn", broadcast.level());
        } finally {
            bridge.stop();
        }
    }

    // ---- 测试用替身类 ----

    static final class FakeCommandSource {
        final String name;

        FakeCommandSource(String name) {
            this.name = name;
        }
    }

    static final class FakePermissionSet {
        final boolean all;

        FakePermissionSet(boolean all) {
            this.all = all;
        }
    }

    @SuppressWarnings("unused")
    static final class LegacyStack {
        private final FakeCommandSource source;
        private final String pos;
        private final String rot;
        private final String level;
        private final int permissionLevel;
        private final String textName;
        private final String displayName;
        private final String server;
        private final Object entity;

        public LegacyStack(
                FakeCommandSource source,
                String pos,
                String rot,
                String level,
                int permissionLevel,
                String textName,
                String displayName,
                String server,
                Object entity) {
            this.source = source;
            this.pos = pos;
            this.rot = rot;
            this.level = level;
            this.permissionLevel = permissionLevel;
            this.textName = textName;
            this.displayName = displayName;
            this.server = server;
            this.entity = entity;
        }
    }

    @SuppressWarnings("unused")
    static final class ModernStack {
        private final FakeCommandSource source;
        private final String pos;
        private final String rot;
        private final String level;
        private final FakePermissionSet permissions;
        private final String textName;
        private final String displayName;
        private final String server;
        private final Object entity;

        public ModernStack(
                FakeCommandSource source,
                String pos,
                String rot,
                String level,
                FakePermissionSet permissions,
                String textName,
                String displayName,
                String server,
                Object entity) {
            this.source = source;
            this.pos = pos;
            this.rot = rot;
            this.level = level;
            this.permissions = permissions;
            this.textName = textName;
            this.displayName = displayName;
            this.server = server;
            this.entity = entity;
        }
    }

    @SuppressWarnings("unused")
    static final class LegacyProfile {
        private final String name;

        LegacyProfile(String name) {
            this.name = name;
        }

        public String getName() {
            return name;
        }
    }

    record ModernProfile(String name) {}

    @SuppressWarnings("unused")
    static final class LegacyUuidProfile {
        private final UUID id;
        private final String name;

        LegacyUuidProfile(UUID id, String name) {
            this.id = id;
            this.name = name;
        }

        public UUID getId() {
            return id;
        }

        public String getName() {
            return name;
        }
    }

    record ModernUuidProfile(UUID id, String name) {}

    @SuppressWarnings("unused")
    static class FakeStoredUserEntry {
        private final Object user;

        FakeStoredUserEntry(Object user) {
            this.user = user;
        }
    }

    static final class FakeSubStoredUserEntry extends FakeStoredUserEntry {
        FakeSubStoredUserEntry(Object user) {
            super(user);
        }
    }

    @SuppressWarnings("unused")
    static final class PublicStoredUserEntry {
        private final Object user;

        PublicStoredUserEntry(Object user) {
            this.user = user;
        }

        public Object getUser() {
            return user;
        }
    }

    @SuppressWarnings("unused")
    static final class LegacyPermStack {
        private final int level;

        LegacyPermStack(int level) {
            this.level = level;
        }

        public boolean hasPermission(int required) {
            return level >= required;
        }
    }

    private static class FakePlatform implements ModPlatform {
        private final Path configDir;
        private final Map<UUID, String> online;

        FakePlatform(Path configDir, List<UUID> onlineUuids) {
            this.configDir = configDir;
            Map<UUID, String> map = new LinkedHashMap<>(onlineUuids.size());
            for (UUID id : onlineUuids) {
                map.put(id, "");
            }
            this.online = map;
        }

        FakePlatform(Path configDir, Map<UUID, String> online) {
            this.configDir = configDir;
            this.online = new LinkedHashMap<>(online);
        }

        @Override
        public Path configDirectory() {
            return configDir;
        }

        @Override
        public String modVersion() {
            return "1.0.0-test";
        }

        @Override
        public KbLogger logger() {
            return new KbLogger() {
                @Override
                public void debug(String message) {}

                @Override
                public void info(String message) {}

                @Override
                public void warn(String message) {}

                @Override
                public void error(String message, Throwable error) {}
            };
        }

        @Override
        public void runOnMainThread(Runnable task) {
            task.run();
        }

        @Override
        public void broadcastPlainText(String message) {}

        @Override
        public List<UUID> onlinePlayerUuids() {
            return new ArrayList<>(online.keySet());
        }

        @Override
        public Map<UUID, String> onlinePlayers() {
            return new LinkedHashMap<>(online);
        }

        @Override
        public CommandResultBody executeConsoleCommand(String command) {
            return CommandResultBody.success(List.of("executed: " + command));
        }
    }

    private static final class TestPeerClient implements AutoCloseable {
        private final WebSocket ws;
        private final BlockingQueue<Frame> inbound;

        private TestPeerClient(WebSocket ws, BlockingQueue<Frame> inbound) {
            this.ws = ws;
            this.inbound = inbound;
        }

        static TestPeerClient connect(int port, String token) throws Exception {
            BlockingQueue<Frame> queue = new LinkedBlockingQueue<>();
            StringBuilder buffer = new StringBuilder();
            WebSocket ws = HttpClient.newHttpClient()
                    .newWebSocketBuilder()
                    .subprotocols(ProtocolVersions.WS_SUBPROTOCOL)
                    .buildAsync(URI.create("ws://127.0.0.1:" + port), new WebSocket.Listener() {
                        @Override
                        public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
                            buffer.append(data);
                            if (last) {
                                String full = buffer.toString();
                                buffer.setLength(0);
                                queue.add(FrameCodec.parseWire(full));
                            }
                            webSocket.request(1);
                            return null;
                        }
                    })
                    .get(5, TimeUnit.SECONDS);

            ws.request(1);
            String helloId = UUID.randomUUID().toString();
            String hello = String.format(
                    "{\"header\":{\"type\":\"hello\",\"id\":\"%s\"},\"body\":{\"peerId\":\"test-peer\",\"platform\":\"onebot\",\"version\":\"1.0.0\",\"protocolVersion\":\"%s\",\"token\":\"%s\"}}",
                    helloId, ProtocolVersions.PROTOCOL_VERSION, token);
            ws.sendText(hello, true).get(5, TimeUnit.SECONDS);

            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while (System.nanoTime() < deadline) {
                Frame frame = queue.poll(200, TimeUnit.MILLISECONDS);
                if (frame == null) {
                    continue;
                }
                if ("hello_ack".equals(frame.type()) && helloId.equals(frame.id())) {
                    assertTrue(
                            OutboundFrames.helloAck(frame)
                                    instanceof com.kurobridge.pure.core.protocol.message.HelloAckBody.Ok,
                            "hello_ack failed");
                    return new TestPeerClient(ws, queue);
                }
            }
            throw new AssertionError("Timed out waiting for hello_ack");
        }

        void sendJson(String json) throws Exception {
            ws.sendText(json, true).get(5, TimeUnit.SECONDS);
        }

        Frame awaitFrame(java.util.function.Predicate<Frame> predicate, int timeoutSeconds)
                throws InterruptedException {
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(timeoutSeconds);
            while (System.nanoTime() < deadline) {
                long remainingMs = Math.max(1L, TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime()));
                Frame frame = inbound.poll(remainingMs, TimeUnit.MILLISECONDS);
                if (frame != null && predicate.test(frame)) {
                    return frame;
                }
            }
            throw new AssertionError("Timed out waiting for expected frame");
        }

        Frame pollFrame(java.util.function.Predicate<Frame> predicate, long waitMillis) throws InterruptedException {
            long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(waitMillis);
            while (System.nanoTime() < deadline) {
                long remainingMs = Math.max(1L, TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime()));
                Frame frame = inbound.poll(remainingMs, TimeUnit.MILLISECONDS);
                if (frame != null && predicate.test(frame)) {
                    return frame;
                }
            }
            return null;
        }

        void drainType(String type) {
            inbound.removeIf(frame -> type.equals(frame.type()));
        }

        @Override
        public void close() {
            try {
                ws.sendClose(WebSocket.NORMAL_CLOSURE, "done").get(2, TimeUnit.SECONDS);
            } catch (Exception ignored) {
                ws.abort();
            }
        }
    }
}
