package com.kurobridge.pure.core.business;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kurobridge.pure.core.protocol.message.CommandBody;
import com.kurobridge.pure.core.protocol.message.CommandResultBody;
import com.kurobridge.pure.core.protocol.message.CommandSource;
import com.kurobridge.pure.core.server.KbLogger;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class WhitelistServiceTest {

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

    private static final class FakeWhitelistGateway implements WhitelistGateway {
        final Set<String> players = new LinkedHashSet<>();
        final List<String> calls = new ArrayList<>();
        RuntimeException failNext;

        @Override
        public CompletableFuture<List<String>> list() {
            calls.add("list");
            if (failNext != null) {
                RuntimeException err = failNext;
                failNext = null;
                return WhitelistGateway.failed(err);
            }
            return CompletableFuture.completedFuture(new ArrayList<>(players));
        }

        @Override
        public CompletableFuture<Void> add(String player) {
            calls.add("add:" + player);
            if (failNext != null) {
                RuntimeException err = failNext;
                failNext = null;
                return WhitelistGateway.failed(err);
            }
            players.add(player);
            return CompletableFuture.completedFuture(null);
        }

        @Override
        public CompletableFuture<Void> remove(String player) {
            calls.add("remove:" + player);
            if (failNext != null) {
                RuntimeException err = failNext;
                failNext = null;
                return WhitelistGateway.failed(err);
            }
            players.removeIf(p -> p.equalsIgnoreCase(player));
            return CompletableFuture.completedFuture(null);
        }
    }

    @Test
    void selfServiceBindMeUnbindAndQuotaEnforcement() {
        FakeWhitelistGateway gateway = new FakeWhitelistGateway();
        PureConfig.WhitelistConfig config =
                new PureConfig.WhitelistConfig(true, false, 1, PureConfig.WhitelistConfig.DEFAULT_USERNAME_REGEX);
        WhitelistService service = new WhitelistService(gateway, config, NOOP_LOGGER);
        AdminTable admins = new AdminTable(List.of());

        // Invalid username rejected before touching gateway
        CommandResultBody invalid = service.tryHandle(
                        new CommandBody("whitelist bind ab", new CommandSource("100", "u1")), admins, true)
                .join();
        assertFalse(invalid.ok());
        assertTrue(invalid.error().contains("非法玩家名"));
        assertTrue(gateway.calls.isEmpty());

        // Self-service bind succeeds
        CommandResultBody bound = service.tryHandle(
                        new CommandBody("whitelist bind Steve", new CommandSource("100", "u1")), admins, true)
                .join();
        assertTrue(bound.ok());
        assertEquals(List.of("add:Steve"), gateway.calls);
        assertTrue(gateway.players.contains("Steve"));

        // Second bind hits maxBindingsPerUser=1
        CommandResultBody quota = service.tryHandle(
                        new CommandBody("kb whitelist bind Alex", new CommandSource("100", "u1")), admins, true)
                .join();
        assertFalse(quota.ok());
        assertTrue(quota.error().contains("上限"));

        // Another user cannot hijack Steve
        CommandResultBody hijack = service.tryHandle(
                        new CommandBody("whitelist bind steve", new CommandSource("100", "u2")), admins, true)
                .join();
        assertFalse(hijack.ok());
        assertTrue(hijack.error().contains("已被其他用户绑定"));

        // `me` shows current binding
        CommandResultBody me = service.tryHandle(
                        new CommandBody("whitelist me", new CommandSource("100", "u1")), admins, true)
                .join();
        assertTrue(me.ok());
        assertTrue(me.output().get(0).contains("Steve"));

        // `unbind` removes from gateway and clears binding
        CommandResultBody unbound = service.tryHandle(
                        new CommandBody("whitelist unbind", new CommandSource("100", "u1")), admins, true)
                .join();
        assertTrue(unbound.ok());
        assertEquals(List.of("add:Steve", "remove:Steve"), gateway.calls);
        assertFalse(gateway.players.contains("Steve"));
    }

    @Test
    void approvalFlowQueuesAndAdminApprovesOrRejects() {
        FakeWhitelistGateway gateway = new FakeWhitelistGateway();
        PureConfig.WhitelistConfig config =
                new PureConfig.WhitelistConfig(true, true, 1, PureConfig.WhitelistConfig.DEFAULT_USERNAME_REGEX);
        WhitelistService service = new WhitelistService(gateway, config, NOOP_LOGGER);
        AdminTable admins = new AdminTable(List.of(new PureConfig.AdminMapping("100", List.of("admin1"))));

        // Guest submits two requests (different users)
        CommandResultBody req1 = service.tryHandle(
                        new CommandBody("whitelist bind Alex", new CommandSource("100", "u1")), admins, true)
                .join();
        assertTrue(req1.ok());
        assertTrue(req1.output().get(0).contains("等待管理员审批"));
        assertTrue(gateway.calls.isEmpty());

        CommandResultBody req2 = service.tryHandle(
                        new CommandBody("whitelist bind Bob", new CommandSource("100", "u2")), admins, true)
                .join();
        assertTrue(req2.ok());

        // Non-admin cannot view pending or approve
        CommandResultBody deniedPending = service.tryHandle(
                        new CommandBody("whitelist pending", new CommandSource("100", "u1")), admins, true)
                .join();
        assertFalse(deniedPending.ok());
        assertEquals("forbidden", deniedPending.error());

        // Admin views pending
        CommandResultBody pending = service.tryHandle(
                        new CommandBody("kb whitelist pending", new CommandSource("100", "admin1")), admins, true)
                .join();
        assertTrue(pending.ok());
        assertEquals(2, pending.output().size());

        // Admin approves Alex -> hits gateway.add("Alex")
        CommandResultBody approved = service.tryHandle(
                        new CommandBody("whitelist approve Alex", new CommandSource("100", "admin1")), admins, true)
                .join();
        assertTrue(approved.ok());
        assertEquals(List.of("add:Alex"), gateway.calls);

        // Admin rejects Bob -> does not hit gateway
        CommandResultBody rejected = service.tryHandle(
                        new CommandBody("whitelist reject Bob", new CommandSource("100", "admin1")), admins, true)
                .join();
        assertTrue(rejected.ok());
        assertEquals(List.of("add:Alex"), gateway.calls);
    }

    @Test
    void selfServiceDisabledAndUnboundChannelAreRejected() {
        FakeWhitelistGateway gateway = new FakeWhitelistGateway();
        WhitelistService service = new WhitelistService(gateway, PureConfig.WhitelistConfig.defaults(), NOOP_LOGGER);
        AdminTable admins = new AdminTable(List.of());

        CommandResultBody disabled = service.tryHandle(
                        new CommandBody("whitelist bind Steve", new CommandSource("100", "u1")), admins, true)
                .join();
        assertFalse(disabled.ok());
        assertTrue(disabled.error().contains("未开启"));

        service.updateConfig(
                new PureConfig.WhitelistConfig(true, false, 1, PureConfig.WhitelistConfig.DEFAULT_USERNAME_REGEX));
        CommandResultBody unbound = service.tryHandle(
                        new CommandBody("whitelist bind Steve", new CommandSource("999", "u1")), admins, false)
                .join();
        assertFalse(unbound.ok());
        assertEquals("forbidden", unbound.error());
    }

    @Test
    void standardAdminCommandsRouteThroughGatewayAndRespectPublicAllowed() {
        FakeWhitelistGateway gateway = new FakeWhitelistGateway();
        WhitelistService service = new WhitelistService(gateway, PureConfig.WhitelistConfig.defaults(), NOOP_LOGGER);
        AdminTable admins = new AdminTable(
                List.of(new PureConfig.AdminMapping("100", List.of("admin1"))),
                new PureConfig.CommandPolicyConfig(List.of("whitelist list"), List.of(), List.of()));

        // Admin adds Steve via gateway
        CommandResultBody added = service.tryHandle(
                        new CommandBody("whitelist add Steve", new CommandSource("100", "admin1")), admins, true)
                .join();
        assertTrue(added.ok());
        assertEquals(List.of("add:Steve"), gateway.calls);

        // Ordinary guest can run `whitelist list` because it is in publicAllowed
        CommandResultBody guestList = service.tryHandle(
                        new CommandBody("whitelist list", new CommandSource("100", "guest")), admins, true)
                .join();
        assertTrue(guestList.ok());
        assertEquals(List.of("Steve"), guestList.output());

        // Ordinary guest cannot run `whitelist add`
        CommandResultBody guestAdd = service.tryHandle(
                        new CommandBody("whitelist add Hacker", new CommandSource("100", "guest")), admins, true)
                .join();
        assertFalse(guestAdd.ok());
        assertEquals("forbidden", guestAdd.error());

        // Gateway failure surfaces clearly
        gateway.failNext = new IllegalStateException("console error");
        CommandResultBody failed = service.tryHandle(
                        new CommandBody("whitelist remove Steve", new CommandSource("100", "admin1")), admins, true)
                .join();
        assertFalse(failed.ok());
        assertTrue(failed.error().contains("console error"));
    }

    @Test
    void persistsBindingsAcrossRestarts(@TempDir Path tempDir) {
        Path stateFile = tempDir.resolve("whitelist-bindings.json");
        FakeWhitelistGateway gateway = new FakeWhitelistGateway();
        PureConfig.WhitelistConfig config =
                new PureConfig.WhitelistConfig(true, false, 1, PureConfig.WhitelistConfig.DEFAULT_USERNAME_REGEX);
        AdminTable admins = new AdminTable(List.of());

        WhitelistService first = new WhitelistService(gateway, config, stateFile, NOOP_LOGGER);
        assertTrue(
                first.tryHandle(new CommandBody("whitelist bind Steve", new CommandSource("100", "u1")), admins, true)
                        .join()
                        .ok());

        WhitelistService reloaded = new WhitelistService(gateway, config, stateFile, NOOP_LOGGER);
        CommandResultBody me = reloaded.tryHandle(
                        new CommandBody("whitelist me", new CommandSource("100", "u1")), admins, true)
                .join();
        assertTrue(me.ok());
        assertTrue(me.output().get(0).contains("Steve"));
    }

    @Test
    void withoutGatewayStandardWhitelistFallsThroughToCommandExecutor() {
        WhitelistService service = new WhitelistService(null, PureConfig.WhitelistConfig.defaults(), NOOP_LOGGER);
        AdminTable admins = new AdminTable(List.of(new PureConfig.AdminMapping("100", List.of("admin1"))));

        // Standard `whitelist list` returns null so BridgeRelay falls through to raw commandExecutor
        assertNull(
                service.tryHandle(new CommandBody("whitelist list", new CommandSource("100", "admin1")), admins, true));

        // Explicit `kb whitelist bind` returns clear unavailable error
        CommandResultBody unavailable = service.tryHandle(
                        new CommandBody("kb whitelist bind Steve", new CommandSource("100", "u1")), admins, true)
                .join();
        assertFalse(unavailable.ok());
        assertTrue(unavailable.error().contains("未启用"));
    }
}
