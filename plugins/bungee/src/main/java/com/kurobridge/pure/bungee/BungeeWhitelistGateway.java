// 代理端白名单网关（BungeeCord / Waterfall）：探测代理端 whitelist 命令存在性并委派执行
package com.kurobridge.pure.bungee;

import com.kurobridge.pure.core.business.WhitelistGateway;
import com.kurobridge.pure.core.protocol.message.CommandResultBody;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import net.md_5.bungee.api.plugin.Plugin;

/**
 * BungeeCord / Waterfall 代理端白名单网关：
 *
 * <p>BungeeCord 代理端本身不存在原生 {@code whitelist.json}，仅当代理端安装并注册了兼容
 * {@code /whitelist} 的插件命令时才经 {@link BungeeCommandDispatcher} 委派执行；否则返回
 * {@link UnsupportedOperationException}，指路在代理端安装白名单插件或在后端子服部署 PureJE。
 */
public final class BungeeWhitelistGateway implements WhitelistGateway {

    static final String UNSUPPORTED_MESSAGE =
            "代理端无原生 whitelist.json 且未检测到代理白名单命令（whitelist）；请在代理端安装兼容 /whitelist 命令的白名单插件，或在后端子服部署 PureJE 以使用原生白名单";

    private final Plugin plugin;
    private final BungeeCommandDispatcher dispatcher;

    public BungeeWhitelistGateway(Plugin plugin, BungeeCommandDispatcher dispatcher) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.dispatcher = Objects.requireNonNull(dispatcher, "dispatcher");
    }

    @Override
    public CompletableFuture<List<String>> list() {
        if (!hasWhitelistCommand()) {
            return WhitelistGateway.failed(new UnsupportedOperationException(UNSUPPORTED_MESSAGE));
        }
        CommandResultBody result = dispatcher.execute("whitelist list");
        if (!result.ok()) {
            return WhitelistGateway.failed(new IllegalStateException(result.error()));
        }
        return CompletableFuture.completedFuture(result.output() == null ? Collections.emptyList() : result.output());
    }

    @Override
    public CompletableFuture<Void> add(String player) {
        String safe = sanitizePlayer(player);
        if (safe == null) {
            return WhitelistGateway.failed(new IllegalArgumentException("非法玩家名：" + player));
        }
        if (!hasWhitelistCommand()) {
            return WhitelistGateway.failed(new UnsupportedOperationException(UNSUPPORTED_MESSAGE));
        }
        return voidResult(dispatcher.execute("whitelist add " + safe));
    }

    @Override
    public CompletableFuture<Void> remove(String player) {
        String safe = sanitizePlayer(player);
        if (safe == null) {
            return WhitelistGateway.failed(new IllegalArgumentException("非法玩家名：" + player));
        }
        if (!hasWhitelistCommand()) {
            return WhitelistGateway.failed(new UnsupportedOperationException(UNSUPPORTED_MESSAGE));
        }
        return voidResult(dispatcher.execute("whitelist remove " + safe));
    }

    private boolean hasWhitelistCommand() {
        return plugin.getProxy()
                .getPluginManager()
                .isExecutableCommand("whitelist", plugin.getProxy().getConsole());
    }

    private static String sanitizePlayer(String player) {
        if (player == null) {
            return null;
        }
        String trimmed = player.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        for (int i = 0; i < trimmed.length(); i++) {
            char c = trimmed.charAt(i);
            if (Character.isWhitespace(c) || Character.isISOControl(c)) {
                return null;
            }
        }
        return trimmed;
    }

    private static CompletableFuture<Void> voidResult(CommandResultBody result) {
        if (!result.ok()) {
            return WhitelistGateway.failed(new IllegalStateException(result.error()));
        }
        return CompletableFuture.completedFuture(null);
    }
}
