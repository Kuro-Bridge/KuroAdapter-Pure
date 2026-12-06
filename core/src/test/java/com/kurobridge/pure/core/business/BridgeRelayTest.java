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
}
