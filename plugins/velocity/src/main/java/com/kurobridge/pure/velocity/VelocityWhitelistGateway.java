// 代理端白名单网关（Velocity 3.x）：探测代理端 whitelist 命令存在性并委派异步执行
package com.kurobridge.pure.velocity;

import com.kurobridge.pure.core.business.WhitelistGateway;
import com.kurobridge.pure.core.protocol.message.CommandResultBody;
import com.velocitypowered.api.proxy.ProxyServer;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;

/**
 * Velocity 3.x 代理端白名单网关：
 *
 * <p>Velocity 代理端本身不存在原生 {@code whitelist.json}，仅当代理端安装并注册了兼容
 * {@code /whitelist} 的插件命令时才经 {@link VelocityCommandDispatcher} 委派执行；否则返回
 * {@link UnsupportedOperationException}，指路在代理端安装白名单插件或在后端子服部署 PureJE。
 */
public final class VelocityWhitelistGateway implements WhitelistGateway {

    static final String UNSUPPORTED_MESSAGE =
            "代理端无原生 whitelist.json 且未检测到代理白名单命令（whitelist）；请在代理端安装兼容 /whitelist 命令的白名单插件，或在后端子服部署 PureJE 以使用原生白名单";

    private final ProxyServer proxy;
    private final VelocityCommandDispatcher dispatcher;

    public VelocityWhitelistGateway(ProxyServer proxy, VelocityCommandDispatcher dispatcher) {
        this.proxy = Objects.requireNonNull(proxy, "proxy");
        this.dispatcher = Objects.requireNonNull(dispatcher, "dispatcher");
    }

    @Override
    public CompletableFuture<List<String>> list() {
        if (!hasWhitelistCommand()) {
            return WhitelistGateway.failed(new UnsupportedOperationException(UNSUPPORTED_MESSAGE));
        }
        return dispatcher.execute("whitelist list").thenCompose(result -> {
            if (!result.ok()) {
                return WhitelistGateway.failed(new IllegalStateException(result.error()));
            }
            return CompletableFuture.completedFuture(
                    result.output() == null ? Collections.emptyList() : result.output());
        });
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
        return dispatcher.execute("whitelist add " + safe).thenCompose(VelocityWhitelistGateway::voidResult);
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
        return dispatcher.execute("whitelist remove " + safe).thenCompose(VelocityWhitelistGateway::voidResult);
    }

    private boolean hasWhitelistCommand() {
        return proxy.getCommandManager().hasCommand("whitelist");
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
