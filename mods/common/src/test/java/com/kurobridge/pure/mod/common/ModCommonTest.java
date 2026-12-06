// :common 单元测试：文本清洗、命令输出收集、跨版本反射 Compat、ModBridge 生命周期与热重载
package com.kurobridge.pure.mod.common;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kurobridge.pure.core.protocol.message.CommandResultBody;
import com.kurobridge.pure.core.server.KbLogger;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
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
    static final class LegacyPermStack {
        private final int level;

        LegacyPermStack(int level) {
            this.level = level;
        }

        public boolean hasPermission(int required) {
            return level >= required;
        }
    }

    private static final class FakePlatform implements ModPlatform {
        private final Path configDir;
        private final List<UUID> online;

        FakePlatform(Path configDir, List<UUID> online) {
            this.configDir = configDir;
            this.online = online;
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
            return online;
        }

        @Override
        public CommandResultBody executeConsoleCommand(String command) {
            return CommandResultBody.success(List.of("executed: " + command));
        }
    }
}
