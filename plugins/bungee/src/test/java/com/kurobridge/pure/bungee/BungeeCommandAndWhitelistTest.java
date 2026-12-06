package com.kurobridge.pure.bungee;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.atomic.AtomicBoolean;
import net.md_5.bungee.api.CommandSender;
import net.md_5.bungee.api.chat.TextComponent;
import net.md_5.bungee.api.plugin.Command;
import org.junit.jupiter.api.Test;

final class BungeeCommandAndWhitelistTest {

    @Test
    void kurobridgeCommandRoutesPermissionsBroadcastAndTabComplete() {
        AtomicBoolean reloaded = new AtomicBoolean(false);
        List<String[]> broadcasts = new ArrayList<>();
        AtomicBoolean broadcastEnabled = new AtomicBoolean(true);

        BungeeKurobridgeCommand cmd = new BungeeKurobridgeCommand(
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

        BungeeTestSupport.StubCommandSender guest = new BungeeTestSupport.StubCommandSender("Guest", Set.of());
        BungeeTestSupport.StubCommandSender broadcaster =
                new BungeeTestSupport.StubCommandSender("Broadcaster", Set.of("kurobridge.broadcast"));
        BungeeTestSupport.StubCommandSender reloader =
                new BungeeTestSupport.StubCommandSender("Reloader", Set.of("kurobridge.reload"));

        assertFalse(cmd.hasPermission(guest));
        assertTrue(cmd.hasPermission(broadcaster));
        assertTrue(cmd.hasPermission(reloader));

        // Tab complete respects per-subcommand permissions and prefix
        assertEquals(List.of(), cmd.onTabComplete(guest, new String[] {""}));
        assertEquals(List.of("broadcast"), cmd.onTabComplete(broadcaster, new String[] {""}));
        assertEquals(List.of("reload", "broadcast"), cmd.onTabComplete(reloader, new String[] {""}));
        assertEquals(List.of("broadcast"), cmd.onTabComplete(reloader, new String[] {"br"}));
        assertEquals(List.of(), cmd.onTabComplete(reloader, new String[] {"broadcast", "hi"}));

        // Broadcaster cannot reload, but can broadcast
        cmd.execute(broadcaster, new String[] {"reload"});
        assertFalse(reloaded.get());
        assertEquals(List.of("缺少 kurobridge.reload 权限"), broadcaster.messages);

        cmd.execute(broadcaster, new String[] {"broadcast", "服务器", "维护通知"});
        assertEquals(1, broadcasts.size());
        assertEquals("服务器 维护通知", broadcasts.get(0)[0]);
        assertEquals("Broadcaster", broadcasts.get(0)[1]);
        assertEquals("info", broadcasts.get(0)[2]);
        assertEquals("已投递系统广播至 KuroBridge 绑定频道", broadcaster.messages.get(1));

        // Reloader can both reload and broadcast
        cmd.execute(reloader, new String[] {"reload"});
        assertTrue(reloaded.get());
        assertEquals("重载完成", reloader.messages.get(0));

        cmd.execute(reloader, new String[] {"broadcast", "hello"});
        assertEquals(2, broadcasts.size());

        // Blank broadcast rejected
        cmd.execute(broadcaster, new String[] {"broadcast", "   "});
        assertEquals(2, broadcasts.size());
        assertTrue(broadcaster.messages.get(2).contains("用法：/kurobridge broadcast"));

        // Disabled runtime feedback
        broadcastEnabled.set(false);
        cmd.execute(broadcaster, new String[] {"broadcast", "offline"});
        assertEquals("KuroBridgePure 未启用，无法发送系统广播", broadcaster.messages.get(3));
    }

    @Test
    void whitelistGatewayFailsGracefullyWhenNoProxyWhitelistCommandExists() {
        BungeeTestSupport.StubCommandSender console = new BungeeTestSupport.StubCommandSender("CONSOLE", Set.of("*"));
        BungeeTestSupport.StubProxyServer proxy = new BungeeTestSupport.StubProxyServer(console);
        BungeeTestSupport.StubPlugin plugin = new BungeeTestSupport.StubPlugin(proxy);
        BungeeWhitelistGateway gateway = new BungeeWhitelistGateway(plugin, new BungeeCommandDispatcher(plugin));

        assertFailedWith(UnsupportedOperationException.class, gateway.list());
        assertFailedWith(UnsupportedOperationException.class, gateway.add("Steve"));
        assertFailedWith(UnsupportedOperationException.class, gateway.remove("Steve"));

        assertFailedWith(IllegalArgumentException.class, gateway.add(null));
        assertFailedWith(IllegalArgumentException.class, gateway.add("   "));
        assertFailedWith(IllegalArgumentException.class, gateway.add("Bad Name"));
        assertFailedWith(IllegalArgumentException.class, gateway.remove("Bad\nName"));
    }

    @Test
    void whitelistGatewayDelegatesToProxyWhitelistCommandWhenRegistered() {
        BungeeTestSupport.StubCommandSender console = new BungeeTestSupport.StubCommandSender("CONSOLE", Set.of("*"));
        BungeeTestSupport.StubProxyServer proxy = new BungeeTestSupport.StubProxyServer(console);
        BungeeTestSupport.StubPlugin plugin = new BungeeTestSupport.StubPlugin(proxy);

        List<String> executed = new ArrayList<>();
        proxy.pluginManager.registerCommand(plugin, new Command("whitelist") {
            @Override
            public void execute(CommandSender sender, String[] args) {
                executed.add(String.join(" ", args));
                if (args.length > 0 && "list".equals(args[0])) {
                    sender.sendMessage(new TextComponent("§aWhitelisted: Steve, Alex"));
                } else {
                    sender.sendMessage(new TextComponent("ok"));
                }
            }
        });

        BungeeCommandDispatcher dispatcher = new BungeeCommandDispatcher(plugin);
        BungeeWhitelistGateway gateway = new BungeeWhitelistGateway(plugin, dispatcher);
        assertEquals(List.of("Whitelisted: Steve, Alex"), gateway.list().join());
        gateway.add(" Steve ").join();
        gateway.remove("Alex").join();
        assertEquals(List.of("list", "add Steve", "remove Alex"), executed);

        assertFalse(dispatcher.execute("nonexistent_cmd").ok());
    }

    private static <T extends Throwable> void assertFailedWith(Class<T> type, CompletableFuture<?> future) {
        CompletionException ex = assertThrows(CompletionException.class, future::join);
        assertInstanceOf(type, ex.getCause());
    }
}
