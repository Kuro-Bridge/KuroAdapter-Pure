package com.kurobridge.pure.velocity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.velocitypowered.api.command.CommandSource;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.atomic.AtomicBoolean;
import net.kyori.adventure.text.Component;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

final class VelocityCommandAndWhitelistTest {

    @Test
    void kurobridgeCommandRoutesPermissionsBroadcastAndSuggest() {
        AtomicBoolean reloaded = new AtomicBoolean(false);
        List<String[]> broadcasts = new ArrayList<>();
        AtomicBoolean broadcastEnabled = new AtomicBoolean(true);

        VelocityKurobridgeCommand cmd = new VelocityKurobridgeCommand(
                feedback -> {
                    reloaded.set(true);
                    feedback.accept("重载完成");
                },
                (msg, src, level) -> {
                    if (!broadcastEnabled.get()) {
                        return false;
                    }
                    broadcasts.add(new String[] {msg, src, level});
                    return true;
                });

        List<String> guestMsgs = new ArrayList<>();
        CommandSource guest = VelocityTestStubs.commandSource(Set.of(), guestMsgs);
        List<String> consoleMsgs = new ArrayList<>();
        CommandSource consoleBroadcaster = VelocityTestStubs.commandSource(Set.of("kurobridge.broadcast"), consoleMsgs);
        List<String> playerMsgs = new ArrayList<>();
        Player playerReloader =
                VelocityTestStubs.player(UUID.randomUUID(), "Steve", "lobby", Set.of("kurobridge.reload"), playerMsgs);

        assertFalse(cmd.hasPermission(VelocityTestStubs.invocation(guest)));
        assertTrue(cmd.hasPermission(VelocityTestStubs.invocation(consoleBroadcaster)));
        assertTrue(cmd.hasPermission(VelocityTestStubs.invocation(playerReloader)));

        assertEquals(List.of(), cmd.suggest(VelocityTestStubs.invocation(guest)));
        assertEquals(List.of("broadcast"), cmd.suggest(VelocityTestStubs.invocation(consoleBroadcaster)));
        assertEquals(List.of("reload", "broadcast"), cmd.suggest(VelocityTestStubs.invocation(playerReloader)));
        assertEquals(List.of("broadcast"), cmd.suggest(VelocityTestStubs.invocation(playerReloader, "br")));
        assertEquals(List.of(), cmd.suggest(VelocityTestStubs.invocation(playerReloader, "broadcast", "hi")));

        // Console broadcaster cannot reload, can broadcast with source = CONSOLE
        cmd.execute(VelocityTestStubs.invocation(consoleBroadcaster, "reload"));
        assertFalse(reloaded.get());
        assertEquals(List.of("缺少 kurobridge.reload 权限"), consoleMsgs);

        cmd.execute(VelocityTestStubs.invocation(consoleBroadcaster, "broadcast", "全服", "公告"));
        assertEquals(1, broadcasts.size());
        assertEquals("全服 公告", broadcasts.get(0)[0]);
        assertEquals("CONSOLE", broadcasts.get(0)[1]);
        assertEquals("info", broadcasts.get(0)[2]);

        // Player reloader can reload and broadcast with source = player username
        cmd.execute(VelocityTestStubs.invocation(playerReloader, "reload"));
        assertTrue(reloaded.get());
        assertEquals("重载完成", playerMsgs.get(0));

        cmd.execute(VelocityTestStubs.invocation(playerReloader, "broadcast", "玩家公告"));
        assertEquals(2, broadcasts.size());
        assertEquals("玩家公告", broadcasts.get(1)[0]);
        assertEquals("Steve", broadcasts.get(1)[1]);
        assertEquals("info", broadcasts.get(1)[2]);

        // Disabled runtime feedback
        broadcastEnabled.set(false);
        cmd.execute(VelocityTestStubs.invocation(consoleBroadcaster, "broadcast", "offline"));
        assertEquals("KuroBridgePure 未启用，无法发送系统广播", consoleMsgs.get(2));
    }

    @Test
    void whitelistGatewayFailsGracefullyWhenNoProxyWhitelistCommandExists() {
        ProxyServer proxy = VelocityTestStubs.proxyServer(
                List.of(), false, (source, command) -> CompletableFuture.completedFuture(false));
        VelocityWhitelistGateway gateway = new VelocityWhitelistGateway(
                proxy, new VelocityCommandDispatcher(proxy, LoggerFactory.getLogger("Test")));

        assertFailedWith(UnsupportedOperationException.class, gateway.list());
        assertFailedWith(UnsupportedOperationException.class, gateway.add("Steve"));
        assertFailedWith(UnsupportedOperationException.class, gateway.remove("Steve"));

        assertFailedWith(IllegalArgumentException.class, gateway.add(null));
        assertFailedWith(IllegalArgumentException.class, gateway.add("   "));
        assertFailedWith(IllegalArgumentException.class, gateway.add("Bad Name"));
        assertFailedWith(IllegalArgumentException.class, gateway.remove("Bad\tName"));
    }

    @Test
    void whitelistGatewayDelegatesAsyncWhenProxyWhitelistCommandIsRegistered() {
        List<String> executed = new ArrayList<>();
        ProxyServer proxy = VelocityTestStubs.proxyServer(List.of(), true, (source, command) -> {
            executed.add(command);
            if ("whitelist list".equals(command)) {
                source.sendMessage(Component.text("Whitelisted: Steve, Alex"));
                return CompletableFuture.completedFuture(true);
            }
            if ("whitelist add fail".equals(command)) {
                return CompletableFuture.completedFuture(false);
            }
            source.sendMessage(Component.text("ok"));
            return CompletableFuture.completedFuture(true);
        });

        VelocityWhitelistGateway gateway = new VelocityWhitelistGateway(
                proxy, new VelocityCommandDispatcher(proxy, LoggerFactory.getLogger("Test")));
        assertEquals(List.of("Whitelisted: Steve, Alex"), gateway.list().join());
        gateway.add(" Steve ").join();
        gateway.remove("Alex").join();
        assertEquals(List.of("whitelist list", "whitelist add Steve", "whitelist remove Alex"), executed);

        assertFailedWith(IllegalStateException.class, gateway.add("fail"));
    }

    private static <T extends Throwable> void assertFailedWith(Class<T> type, CompletableFuture<?> future) {
        CompletionException ex = assertThrows(CompletionException.class, future::join);
        assertInstanceOf(type, ex.getCause());
    }
}
