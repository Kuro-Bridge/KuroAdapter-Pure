// 白名单网关的模组公共实现：经 ModPlatform#executeConsoleCommand 执行 whitelist add|remove|list
package com.kurobridge.pure.mod.common;

import com.kurobridge.pure.core.business.WhitelistGateway;
import com.kurobridge.pure.core.protocol.message.CommandResultBody;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;

/**
 * 模组端通用白名单网关（SSOT = MC 原生 whitelist.json）：通过 {@link ModPlatform#executeConsoleCommand(String)}
 * 在服务端主线程以控制台身份派发 {@code whitelist} 子命令并收集输出。
 */
public final class ModWhitelistGateway implements WhitelistGateway {

    private final ModPlatform platform;

    public ModWhitelistGateway(ModPlatform platform) {
        this.platform = Objects.requireNonNull(platform, "platform");
    }

    @Override
    public CompletableFuture<List<String>> list() {
        CommandResultBody result = platform.executeConsoleCommand("whitelist list");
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
        return voidResult(platform.executeConsoleCommand("whitelist add " + safe));
    }

    @Override
    public CompletableFuture<Void> remove(String player) {
        String safe = sanitizePlayer(player);
        if (safe == null) {
            return WhitelistGateway.failed(new IllegalArgumentException("非法玩家名：" + player));
        }
        return voidResult(platform.executeConsoleCommand("whitelist remove " + safe));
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
