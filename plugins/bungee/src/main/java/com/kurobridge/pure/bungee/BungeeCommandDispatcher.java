// BungeeCord / Waterfall 命令执行器：以代理控制台权限派发并收集回显行
package com.kurobridge.pure.bungee;

import com.kurobridge.pure.core.protocol.message.CommandResultBody;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.logging.Level;
import java.util.regex.Pattern;
import net.md_5.bungee.api.CommandSender;
import net.md_5.bungee.api.chat.BaseComponent;
import net.md_5.bungee.api.plugin.Plugin;

final class BungeeCommandDispatcher {

    private static final Pattern LEGACY_COLOR = Pattern.compile("(?i)\u00a7[0-9A-FK-ORX]");

    private final Plugin plugin;

    BungeeCommandDispatcher(Plugin plugin) {
        this.plugin = plugin;
    }

    CommandResultBody execute(String command) {
        CommandSender console = plugin.getProxy().getConsole();
        CollectingSender sender = new CollectingSender(console);
        try {
            boolean dispatched = plugin.getProxy().getPluginManager().dispatchCommand(sender, command);
            List<String> lines = sender.collectedLines();
            if (!dispatched && lines.isEmpty()) {
                return CommandResultBody.failure("代理端未找到命令：" + command);
            }
            return CommandResultBody.success(lines);
        } catch (RuntimeException executionFailed) {
            plugin.getLogger().log(Level.WARNING, "Bungee command 执行异常：" + command, executionFailed);
            return CommandResultBody.failure("命令执行异常：" + executionFailed.getMessage());
        }
    }

    private static final class CollectingSender implements CommandSender {

        private final CommandSender delegate;
        private final List<String> lines = new ArrayList<>();

        CollectingSender(CommandSender delegate) {
            this.delegate = delegate;
        }

        synchronized List<String> collectedLines() {
            return Collections.unmodifiableList(new ArrayList<>(lines));
        }

        private synchronized void appendLine(String raw) {
            if (raw == null) {
                return;
            }
            String plain = LEGACY_COLOR.matcher(raw).replaceAll("");
            if (!plain.isEmpty()) {
                lines.add(plain);
            }
        }

        @Override
        public String getName() {
            return delegate.getName();
        }

        @Override
        @SuppressWarnings("deprecation")
        public void sendMessage(String message) {
            appendLine(message);
        }

        @Override
        @SuppressWarnings("deprecation")
        public void sendMessages(String... messages) {
            if (messages == null) {
                return;
            }
            for (String message : messages) {
                appendLine(message);
            }
        }

        @Override
        public void sendMessage(BaseComponent... message) {
            if (message == null) {
                return;
            }
            appendLine(BaseComponent.toPlainText(message));
        }

        @Override
        public void sendMessage(BaseComponent message) {
            if (message == null) {
                return;
            }
            appendLine(message.toPlainText());
        }

        @Override
        public Collection<String> getGroups() {
            return delegate.getGroups();
        }

        @Override
        public void addGroups(String... groups) {
            delegate.addGroups(groups);
        }

        @Override
        public void removeGroups(String... groups) {
            delegate.removeGroups(groups);
        }

        @Override
        public boolean hasPermission(String permission) {
            return delegate.hasPermission(permission);
        }

        @Override
        public void setPermission(String permission, boolean value) {
            delegate.setPermission(permission, value);
        }

        @Override
        public Collection<String> getPermissions() {
            return delegate.getPermissions();
        }
    }
}
