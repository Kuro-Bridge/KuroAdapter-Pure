// /kurobridge 命令壳（BungeeCord / Waterfall：支持 reload 与 broadcast 子命令）
package com.kurobridge.pure.bungee;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Consumer;
import net.md_5.bungee.api.CommandSender;
import net.md_5.bungee.api.chat.TextComponent;
import net.md_5.bungee.api.plugin.Command;
import net.md_5.bungee.api.plugin.TabExecutor;

final class BungeeKurobridgeCommand extends Command implements TabExecutor {

    private static final String PERMISSION_RELOAD = "kurobridge.reload";
    private static final String PERMISSION_BROADCAST = "kurobridge.broadcast";
    private static final String USAGE =
            "用法：/kurobridge reload | /kurobridge broadcast <公告内容>（受 forward.events.broadcast 开关控制）";

    @FunctionalInterface
    interface BroadcastAction {
        boolean broadcast(String message, String source, String level);
    }

    private final Consumer<Consumer<String>> reloadAction;
    private final BroadcastAction broadcastAction;

    BungeeKurobridgeCommand(KuroBridgeBungeePlugin plugin) {
        this(plugin::performReload, plugin::broadcastToPlatform);
    }

    BungeeKurobridgeCommand(Consumer<Consumer<String>> reloadAction, BroadcastAction broadcastAction) {
        super("kurobridge");
        this.reloadAction = Objects.requireNonNull(reloadAction, "reloadAction");
        this.broadcastAction = Objects.requireNonNull(broadcastAction, "broadcastAction");
    }

    @Override
    public boolean hasPermission(CommandSender sender) {
        return sender.hasPermission(PERMISSION_RELOAD) || sender.hasPermission(PERMISSION_BROADCAST);
    }

    @Override
    public void execute(CommandSender sender, String[] args) {
        if (args.length == 0) {
            sender.sendMessage(new TextComponent(USAGE));
            return;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        if ("reload".equals(sub)) {
            if (!sender.hasPermission(PERMISSION_RELOAD)) {
                sender.sendMessage(new TextComponent("缺少 kurobridge.reload 权限"));
                return;
            }
            if (args.length != 1) {
                sender.sendMessage(new TextComponent(USAGE));
                return;
            }
            reloadAction.accept(line -> sender.sendMessage(new TextComponent(line)));
            return;
        }
        if ("broadcast".equals(sub)) {
            if (!sender.hasPermission(PERMISSION_BROADCAST) && !sender.hasPermission(PERMISSION_RELOAD)) {
                sender.sendMessage(new TextComponent("缺少 kurobridge.broadcast 权限"));
                return;
            }
            if (args.length < 2) {
                sender.sendMessage(new TextComponent("用法：/kurobridge broadcast <公告内容>"));
                return;
            }
            String message =
                    String.join(" ", Arrays.copyOfRange(args, 1, args.length)).trim();
            if (message.isEmpty()) {
                sender.sendMessage(new TextComponent("用法：/kurobridge broadcast <公告内容>"));
                return;
            }
            if (broadcastAction.broadcast(message, sender.getName(), "info")) {
                sender.sendMessage(new TextComponent("已投递系统广播至 KuroBridge 绑定频道"));
            } else {
                sender.sendMessage(new TextComponent("KuroBridgePure 未启用，无法发送系统广播"));
            }
            return;
        }
        sender.sendMessage(new TextComponent(USAGE));
    }

    @Override
    public Iterable<String> onTabComplete(CommandSender sender, String[] args) {
        if (args.length <= 1) {
            String prefix = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
            List<String> suggestions = new ArrayList<>(2);
            if ("reload".startsWith(prefix) && sender.hasPermission(PERMISSION_RELOAD)) {
                suggestions.add("reload");
            }
            if ("broadcast".startsWith(prefix)
                    && (sender.hasPermission(PERMISSION_BROADCAST) || sender.hasPermission(PERMISSION_RELOAD))) {
                suggestions.add("broadcast");
            }
            return suggestions;
        }
        return Collections.emptyList();
    }
}
