// 白名单网关的 Paper 实现：经同一命令执行机制组 whitelist add|remove|list（ADR-027：SSOT=原生）
package com.kurobridge.pure.paper;

import com.kurobridge.pure.core.business.WhitelistGateway;
import com.kurobridge.pure.core.protocol.message.CommandResultBody;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * 白名单网关（ADR-027：SSOT = MC 原生 whitelist.json，本仓不自建存储）：whitelist 子命令
 * 经 {@link PaperCommandDispatcher} 以 CONSOLE 名义执行并收集输出，与 onCommand 的透传路径
 * 复用同一执行机制。本阶段无调用方（command 帧直传 `whitelist ...` 字符串即达同效），
 * 供结构化调用未来用（如面板/上层 API）。
 *
 * <p>线程契约：方法须在 Bukkit 主线程调用（执行机制的主线程前提）；结果以已完成 future
 * 返回（同步执行完才组结果）。
 */
public final class PaperWhitelistGateway implements WhitelistGateway {

    private final PaperCommandDispatcher dispatcher;

    public PaperWhitelistGateway(PaperCommandDispatcher dispatcher) {
        this.dispatcher = dispatcher;
    }

    @Override
    public CompletableFuture<List<String>> list() {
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
        return voidResult(dispatcher.execute("whitelist add " + safe));
    }

    @Override
    public CompletableFuture<Void> remove(String player) {
        String safe = sanitizePlayer(player);
        if (safe == null) {
            return WhitelistGateway.failed(new IllegalArgumentException("非法玩家名：" + player));
        }
        return voidResult(dispatcher.execute("whitelist remove " + safe));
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
