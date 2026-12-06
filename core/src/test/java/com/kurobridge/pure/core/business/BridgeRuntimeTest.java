package com.kurobridge.pure.core.business;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kurobridge.pure.core.protocol.message.CommandBody;
import com.kurobridge.pure.core.protocol.message.CommandResultBody;
import com.kurobridge.pure.core.protocol.message.CommandSource;
import com.kurobridge.pure.core.server.DirectBusinessScheduler;
import com.kurobridge.pure.core.server.KbLogger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class BridgeRuntimeTest {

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
    void startReloadAndShutdownLifecycle(@TempDir Path tempDir) throws Exception {
        Path configFile = tempDir.resolve(ConfigBootstrap.CONFIG_FILE_NAME);
        Files.writeString(
                configFile,
                """
                {
                  "channels": ["100"],
                  "token": "secret-token",
                  "admins": [{ "channel": "100", "users": ["u1"] }],
                  "server": { "id": "proxy-1" },
                  "ws": { "host": "127.0.0.1" }
                }
                """);

        BridgeRuntime runtime = new BridgeRuntime(tempDir, "1.0.0", NOOP_LOGGER);
        try {
            BridgeRelay relay = runtime.start(
                    DirectBusinessScheduler.INSTANCE,
                    msg -> {},
                    cmd -> CompletableFuture.completedFuture(CommandResultBody.success(List.of("done"))));

            assertTrue(runtime.isRunning());
            assertTrue(runtime.boundPort() > 0);
            assertTrue(relay.onCommand(new CommandBody("say hi", new CommandSource("100", "u1")))
                    .join()
                    .ok());

            // Hot reload admins & channels, change cold field token
            Files.writeString(
                    configFile,
                    """
                    {
                      "channels": ["100", "200"],
                      "token": "new-token",
                      "admins": [{ "channel": "100", "users": ["u2"] }],
                      "server": { "id": "proxy-1" },
                      "ws": { "host": "127.0.0.1" }
                    }
                    """);

            List<String> feedback = new ArrayList<>();
            runtime.reload(feedback::add);

            assertTrue(feedback.stream().anyMatch(line -> line.contains("已重载配置")));
            assertTrue(feedback.stream().anyMatch(line -> line.contains("管理员表")));
            assertTrue(feedback.stream().anyMatch(line -> line.contains("token")));

            assertFalse(relay.onCommand(new CommandBody("say hi", new CommandSource("100", "u1")))
                    .join()
                    .ok());
            assertTrue(relay.onCommand(new CommandBody("say hi", new CommandSource("100", "u2")))
                    .join()
                    .ok());
        } finally {
            runtime.shutdown();
        }
        assertFalse(runtime.isRunning());
        assertEquals(-1, runtime.boundPort());
    }

    @Test
    void failFastWhenTokenIsEmpty(@TempDir Path tempDir) throws Exception {
        Path configFile = tempDir.resolve(ConfigBootstrap.CONFIG_FILE_NAME);
        Files.writeString(
                configFile,
                """
                {
                  "channels": [],
                  "token": "",
                  "ws": { "host": "127.0.0.1" }
                }
                """);

        BridgeRuntime runtime = new BridgeRuntime(tempDir, "1.0.0", NOOP_LOGGER);
        assertThrows(
                ConfigException.class,
                () -> runtime.start(
                        DirectBusinessScheduler.INSTANCE,
                        msg -> {},
                        cmd -> CompletableFuture.completedFuture(CommandResultBody.success(List.of()))));
        assertFalse(runtime.isRunning());
    }

    @Test
    void reloadBeforeStartReportsNotEnabled(@TempDir Path tempDir) {
        BridgeRuntime runtime = new BridgeRuntime(tempDir, "1.0.0", NOOP_LOGGER);
        List<String> feedback = new ArrayList<>();
        runtime.reload(feedback::add);
        assertEquals(1, feedback.size());
        assertTrue(feedback.get(0).contains("未启用"));
    }

    @Test
    void hotReloadUpdatesForwardRulesAndStatusConfig(@TempDir Path tempDir) throws Exception {
        Path configFile = tempDir.resolve(ConfigBootstrap.CONFIG_FILE_NAME);
        Files.writeString(
                configFile,
                """
                {
                  "channels": ["100"],
                  "token": "secret-token",
                  "ws": { "host": "127.0.0.1" },
                  "forward": {
                    "gameToPlatform": true,
                    "platformToGame": true,
                    "filter": { "keywords": [], "regexes": [] }
                  },
                  "status": {
                    "intervalSeconds": 0,
                    "liveQuery": true
                  }
                }
                """);

        List<String> broadcasts = new ArrayList<>();
        com.kurobridge.pure.core.protocol.message.StatusBody initial =
                new com.kurobridge.pure.core.protocol.message.StatusBody(20.0, 1, 5L, List.of("Steve"));
        BridgeRuntime runtime = new BridgeRuntime(tempDir, "1.0.0", NOOP_LOGGER);
        try {
            BridgeRelay relay = runtime.start(
                    DirectBusinessScheduler.INSTANCE,
                    broadcasts::add,
                    cmd -> CompletableFuture.completedFuture(CommandResultBody.success(List.of())),
                    () -> initial);

            relay.onPlatformChat(
                    new com.kurobridge.pure.core.protocol.message.PlatformChatBody("100", "Alice", "badword"));
            assertEquals(List.of("<Alice> badword"), broadcasts);
            assertEquals(
                    java.util.Optional.of(initial.withServerIdIfAbsent(PureConfig.DEFAULT_SERVER_ID)),
                    relay.latestStatus());

            // Hot reload forward filter + status intervalSeconds
            Files.writeString(
                    configFile,
                    """
                    {
                      "channels": ["100"],
                      "token": "secret-token",
                      "ws": { "host": "127.0.0.1" },
                      "forward": {
                        "gameToPlatform": true,
                        "platformToGame": true,
                        "filter": { "keywords": ["badword"], "regexes": [] }
                      },
                      "status": {
                        "intervalSeconds": 1,
                        "liveQuery": false
                      }
                    }
                    """);

            List<String> feedback = new ArrayList<>();
            runtime.reload(feedback::add);
            assertTrue(feedback.stream().anyMatch(line -> line.contains("转发规则")));
            assertTrue(feedback.stream().anyMatch(line -> line.contains("状态上报配置")));

            relay.onPlatformChat(
                    new com.kurobridge.pure.core.protocol.message.PlatformChatBody("100", "Alice", "badword"));
            assertEquals(List.of("<Alice> badword"), broadcasts);
        } finally {
            runtime.shutdown();
        }
    }

    @Test
    void hotReloadUpdatesDisplayFormatPublicCommandsAndWhitelistConfig(@TempDir Path tempDir) throws Exception {
        Path configFile = tempDir.resolve(ConfigBootstrap.CONFIG_FILE_NAME);
        Files.writeString(
                configFile,
                """
                {
                  "channels": ["100"],
                  "token": "secret-token",
                  "ws": { "host": "127.0.0.1" }
                }
                """);

        List<String> broadcasts = new ArrayList<>();
        List<String> addedWhitelist = new ArrayList<>();
        WhitelistGateway gateway = new WhitelistGateway() {
            @Override
            public CompletableFuture<List<String>> list() {
                return CompletableFuture.completedFuture(new ArrayList<>(addedWhitelist));
            }

            @Override
            public CompletableFuture<Void> add(String player) {
                addedWhitelist.add(player);
                return CompletableFuture.completedFuture(null);
            }

            @Override
            public CompletableFuture<Void> remove(String player) {
                addedWhitelist.remove(player);
                return CompletableFuture.completedFuture(null);
            }
        };

        BridgeRuntime runtime = new BridgeRuntime(tempDir, "1.0.0", NOOP_LOGGER);
        try {
            BridgeRelay relay = runtime.start(
                    DirectBusinessScheduler.INSTANCE,
                    broadcasts::add,
                    cmd -> CompletableFuture.completedFuture(CommandResultBody.success(List.of("ran:" + cmd))),
                    null,
                    gateway);

            // Defaults: plain format, no public commands, whitelist self-service off
            relay.onPlatformChat(new com.kurobridge.pure.core.protocol.message.PlatformChatBody("100", "Alice", "hi"));
            assertEquals(List.of("<Alice> hi"), broadcasts);
            assertFalse(relay.onCommand(new CommandBody("list", new CommandSource("100", "guest")))
                    .join()
                    .ok());
            assertFalse(relay.onCommand(new CommandBody("whitelist bind Steve", new CommandSource("100", "guest")))
                    .join()
                    .ok());

            // Hot reload display, commands.publicAllowed, whitelist.selfService
            Files.writeString(
                    configFile,
                    """
                    {
                      "channels": ["100"],
                      "token": "secret-token",
                      "ws": { "host": "127.0.0.1" },
                      "display": {
                        "prefix": "&a[QQ] ",
                        "platformChatFormat": "{prefix}{sender}: {content}",
                        "translateColorCodes": true
                      },
                      "commands": {
                        "publicAllowed": ["list"]
                      },
                      "whitelist": {
                        "selfService": true,
                        "requireApproval": false,
                        "maxBindingsPerUser": 1
                      }
                    }
                    """);

            List<String> feedback = new ArrayList<>();
            runtime.reload(feedback::add);
            assertTrue(feedback.stream().anyMatch(line -> line.contains("消息展示格式")));
            assertTrue(feedback.stream().anyMatch(line -> line.contains("命令权限配置")));
            assertTrue(feedback.stream().anyMatch(line -> line.contains("白名单自助配置")));

            relay.onPlatformChat(new com.kurobridge.pure.core.protocol.message.PlatformChatBody("100", "Bob", "yo"));
            assertEquals(List.of("<Alice> hi", "\u00A7a[QQ] Bob: yo"), broadcasts);

            assertTrue(relay.onCommand(new CommandBody("list", new CommandSource("100", "guest")))
                    .join()
                    .ok());
            assertTrue(relay.onCommand(new CommandBody("whitelist bind Steve", new CommandSource("100", "guest")))
                    .join()
                    .ok());
            assertEquals(List.of("Steve"), addedWhitelist);
        } finally {
            runtime.shutdown();
        }
    }
}
