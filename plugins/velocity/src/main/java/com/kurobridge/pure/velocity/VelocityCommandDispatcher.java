// Velocity 3.x 命令执行器：以控制台权限异步派发并捕获输出回执
package com.kurobridge.pure.velocity;

import com.kurobridge.pure.core.protocol.message.CommandResultBody;
import com.velocitypowered.api.permission.Tristate;
import com.velocitypowered.api.proxy.ConsoleCommandSource;
import com.velocitypowered.api.proxy.ProxyServer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import net.kyori.adventure.audience.MessageType;
import net.kyori.adventure.identity.Identity;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.slf4j.Logger;

final class VelocityCommandDispatcher {

    private final ProxyServer proxy;
    private final Logger logger;

    VelocityCommandDispatcher(ProxyServer proxy, Logger logger) {
        this.proxy = proxy;
        this.logger = logger;
    }

    CompletableFuture<CommandResultBody> execute(String command) {
        CollectingConsoleSource collector = new CollectingConsoleSource(proxy.getConsoleCommandSource());
        try {
            return proxy.getCommandManager().executeAsync(collector, command).handle((executed, error) -> {
                if (error != null) {
                    Throwable cause = error.getCause() != null ? error.getCause() : error;
                    logger.warn("Velocity command 执行异常：{}", command, cause);
                    return CommandResultBody.failure("命令执行异常：" + cause.getMessage());
                }
                List<String> lines = collector.collectedLines();
                if (!Boolean.TRUE.equals(executed) && lines.isEmpty()) {
                    return CommandResultBody.failure("代理端未找到命令：" + command);
                }
                return CommandResultBody.success(lines);
            });
        } catch (RuntimeException executionFailed) {
            logger.warn("Velocity command 派发异常：{}", command, executionFailed);
            return CompletableFuture.completedFuture(
                    CommandResultBody.failure("命令执行异常：" + executionFailed.getMessage()));
        }
    }

    private static final class CollectingConsoleSource implements ConsoleCommandSource {

        private final ConsoleCommandSource delegate;
        private final List<String> lines = new ArrayList<>();

        CollectingConsoleSource(ConsoleCommandSource delegate) {
            this.delegate = delegate;
        }

        synchronized List<String> collectedLines() {
            return Collections.unmodifiableList(new ArrayList<>(lines));
        }

        private synchronized void record(Component message) {
            if (message == null) {
                return;
            }
            String plain = PlainTextComponentSerializer.plainText().serialize(message);
            if (!plain.isEmpty()) {
                lines.add(plain);
            }
        }

        @Override
        public void sendMessage(Component message) {
            record(message);
        }

        @Override
        @SuppressWarnings("deprecation")
        public void sendMessage(Identity source, Component message, MessageType type) {
            record(message);
        }

        @Override
        public Tristate getPermissionValue(String permission) {
            return delegate.getPermissionValue(permission);
        }
    }
}
