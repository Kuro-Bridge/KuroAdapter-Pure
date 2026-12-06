package com.kurobridge.pure.core.business;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kurobridge.pure.core.protocol.message.CommandBody;
import com.kurobridge.pure.core.protocol.message.CommandResultBody;
import com.kurobridge.pure.core.protocol.message.CommandSource;
import com.kurobridge.pure.core.protocol.message.PlatformChatBody;
import com.kurobridge.pure.core.protocol.message.StatusBody;
import com.kurobridge.pure.core.server.KbLogger;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;

final class BridgeRelayTest {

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
    void platformChatBroadcastsOnlyBoundChannels() {
        ConfigBindingStore bindings = new ConfigBindingStore(List.of("100"));
        List<String> broadcasts = new ArrayList<>();
        BridgeRelay relay = new BridgeRelay(
                bindings,
                ForwardRules.EMPTY,
                new AdminTable(List.of()),
                broadcasts::add,
                cmd -> CompletableFuture.completedFuture(CommandResultBody.success(List.of())),
                NOOP_LOGGER);

        relay.onPlatformChat(new PlatformChatBody("100", "Alice", "hello"));
        relay.onPlatformChat(new PlatformChatBody("999", "Bob", "ignored"));

        assertEquals(List.of("<Alice> hello"), broadcasts);
    }

    @Test
    void commandChecksAdminAndSupportsAtomicAdminSwap() {
        ConfigBindingStore bindings = new ConfigBindingStore(List.of("100"));
        List<String> executed = new ArrayList<>();
        BridgeRelay relay = new BridgeRelay(
                bindings,
                ForwardRules.EMPTY,
                new AdminTable(List.of(new PureConfig.AdminMapping("100", List.of("admin1")))),
                msg -> {},
                cmd -> {
                    executed.add(cmd);
                    return CompletableFuture.completedFuture(CommandResultBody.success(List.of("ok:" + cmd)));
                },
                NOOP_LOGGER);

        CommandResultBody denied = relay.onCommand(new CommandBody("list", new CommandSource("100", "guest")))
                .join();
        assertFalse(denied.ok());
        assertEquals("forbidden", denied.error());
        assertTrue(executed.isEmpty());

        CommandResultBody allowed = relay.onCommand(new CommandBody("list", new CommandSource("100", "admin1")))
                .join();
        assertTrue(allowed.ok());
        assertEquals(List.of("ok:list"), allowed.output());
        assertEquals(List.of("list"), executed);

        relay.replaceAdmins(new AdminTable(List.of(new PureConfig.AdminMapping("100", List.of("guest")))));
        CommandResultBody afterSwap = relay.onCommand(new CommandBody("tps", new CommandSource("100", "guest")))
                .join();
        assertTrue(afterSwap.ok());
        assertEquals(List.of("list", "tps"), executed);
    }

    @Test
    void pushStatusUpdatesLatestSnapshotEvenWithoutAttachedServer() {
        BridgeRelay relay = new BridgeRelay(
                new ConfigBindingStore(List.of()),
                ForwardRules.EMPTY,
                new AdminTable(List.of()),
                msg -> {},
                cmd -> CompletableFuture.completedFuture(CommandResultBody.success(List.of())),
                NOOP_LOGGER);

        assertEquals(Optional.empty(), relay.latestStatus());
        StatusBody snapshot = new StatusBody(20.0, 3, 120L);
        relay.pushStatus(snapshot);
        assertEquals(Optional.of(snapshot), relay.latestStatus());
    }

    @Test
    void forwardRulesFilterPlatformChatAndSupportHotReplace() {
        ConfigBindingStore bindings = new ConfigBindingStore(List.of("100"));
        List<String> broadcasts = new ArrayList<>();
        ForwardRules blockBadWord = ForwardRules.fromConfig(new PureConfig.ForwardConfig(
                true, true, java.util.Map.of(), List.of("secret"), List.of("^\\[BLOCK\\]")));
        BridgeRelay relay = new BridgeRelay(
                bindings,
                blockBadWord,
                new AdminTable(List.of()),
                broadcasts::add,
                cmd -> CompletableFuture.completedFuture(CommandResultBody.success(List.of())),
                NOOP_LOGGER);

        relay.onPlatformChat(new PlatformChatBody("100", "Alice", "hello"));
        relay.onPlatformChat(new PlatformChatBody("100", "Bob", "my secret code"));
        relay.onPlatformChat(new PlatformChatBody("100", "Carol", "[BLOCK] ad"));
        assertEquals(List.of("<Alice> hello"), broadcasts);

        // Hot-swap rules to disable platformToGame completely
        relay.replaceRules(ForwardRules.fromConfig(
                new PureConfig.ForwardConfig(true, false, java.util.Map.of(), List.of(), List.of())));
        relay.onPlatformChat(new PlatformChatBody("100", "Alice", "blocked now"));
        assertEquals(List.of("<Alice> hello"), broadcasts);
    }

    @Test
    void latestStatusUsesLiveCollectorWhenEnabledOrCacheMissing() {
        BridgeRelay relay = new BridgeRelay(
                new ConfigBindingStore(List.of()),
                ForwardRules.allowAll(),
                new AdminTable(List.of()),
                msg -> {},
                cmd -> CompletableFuture.completedFuture(CommandResultBody.success(List.of())),
                NOOP_LOGGER);

        StatusBody live1 = new StatusBody(20.0, 1, 10L, List.of("Steve"));
        StatusBody live2 = new StatusBody(19.5, 2, 20L, List.of("Steve", "Alex"));
        java.util.concurrent.atomic.AtomicReference<StatusBody> current =
                new java.util.concurrent.atomic.AtomicReference<>(live1);
        relay.setStatusCollector(current::get);

        // No cache yet -> collects live1
        assertEquals(Optional.of(live1), relay.latestStatus());

        // liveQueryEnabled=true -> collects live2
        current.set(live2);
        assertEquals(Optional.of(live2), relay.latestStatus());

        // liveQueryEnabled=false -> returns cached live2 without re-collecting
        relay.setLiveQueryEnabled(false);
        current.set(new StatusBody(18.0, 0, 30L, List.of()));
        assertEquals(Optional.of(live2), relay.latestStatus());
    }

    @Test
    void platformChatUsesConfigurableFormatterAndSupportsHotReplace() {
        ConfigBindingStore bindings = new ConfigBindingStore(List.of("100"));
        List<String> broadcasts = new ArrayList<>();
        BridgeRelay relay = new BridgeRelay(
                bindings,
                ForwardRules.EMPTY,
                new AdminTable(List.of()),
                broadcasts::add,
                cmd -> CompletableFuture.completedFuture(CommandResultBody.success(List.of())),
                NOOP_LOGGER);

        relay.replaceFormatter(MessageFormatter.fromConfig(
                new PureConfig.DisplayConfig("&a[QQ] ", "{prefix}[{channel}] &b{sender}&r: {content}", true)));
        relay.onPlatformChat(new PlatformChatBody("100", "Alice", "hello"));
        assertEquals(List.of("\u00A7a[QQ] [100] \u00A7bAlice\u00A7r: hello"), broadcasts);

        relay.replaceFormatter(
                MessageFormatter.fromConfig(new PureConfig.DisplayConfig("", "{sender} >> {content}", false)));
        relay.onPlatformChat(new PlatformChatBody("100", "Bob", "world"));
        assertEquals(List.of("\u00A7a[QQ] [100] \u00A7bAlice\u00A7r: hello", "Bob >> world"), broadcasts);
    }

    @Test
    void publicCommandsAllowedForGuestsWhileForbiddenCommandsLogWarn() {
        ConfigBindingStore bindings = new ConfigBindingStore(List.of("100"));
        List<String> warnings = new ArrayList<>();
        KbLogger recordingLogger = new KbLogger() {
            @Override
            public void debug(String message) {}

            @Override
            public void info(String message) {}

            @Override
            public void warn(String message) {
                warnings.add(message);
            }

            @Override
            public void error(String message, Throwable error) {}
        };

        List<String> executed = new ArrayList<>();
        AdminTable admins = new AdminTable(
                List.of(new PureConfig.AdminMapping("100", List.of("admin1"), List.of("*"), List.of("stop"))),
                new PureConfig.CommandPolicyConfig(List.of("list"), List.of(), List.of()));
        BridgeRelay relay = new BridgeRelay(
                bindings,
                ForwardRules.EMPTY,
                admins,
                msg -> {},
                cmd -> {
                    executed.add(cmd);
                    return CompletableFuture.completedFuture(CommandResultBody.success(List.of("ok:" + cmd)));
                },
                recordingLogger);

        // Guest allowed to run `list` in bound channel
        CommandResultBody guestList = relay.onCommand(new CommandBody("list", new CommandSource("100", "guest")))
                .join();
        assertTrue(guestList.ok());
        assertEquals(List.of("list"), executed);

        // Guest denied `say hi` and warn logged
        CommandResultBody guestSay = relay.onCommand(new CommandBody("say hi", new CommandSource("100", "guest")))
                .join();
        assertFalse(guestSay.ok());
        assertEquals("forbidden", guestSay.error());
        assertEquals(1, warnings.size());

        // Admin denied `stop` due to deniedCommands
        CommandResultBody adminStop = relay.onCommand(new CommandBody("stop", new CommandSource("100", "admin1")))
                .join();
        assertFalse(adminStop.ok());
        assertEquals("forbidden", adminStop.error());
        assertEquals(2, warnings.size());
    }
}
