// /kurobridge 命令壳（Velocity 3.x：支持 reload 与 broadcast 子命令）
package com.kurobridge.pure.velocity;

import com.velocitypowered.api.command.CommandSource;
import com.velocitypowered.api.command.SimpleCommand;
import com.velocitypowered.api.proxy.Player;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Consumer;
import net.kyori.adventure.text.Component;

final class VelocityKurobridgeCommand implements SimpleCommand {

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

    VelocityKurobridgeCommand(KuroBridgeVelocityPlugin plugin) {
        this(plugin::performReload, plugin::broadcastToPlatform);
    }

    VelocityKurobridgeCommand(Consumer<Consumer<String>> reloadAction, BroadcastAction broadcastAction) {
        this.reloadAction = Objects.requireNonNull(reloadAction, "reloadAction");
        this.broadcastAction = Objects.requireNonNull(broadcastAction, "broadcastAction");
    }

    @Override
    public void execute(Invocation invocation) {
        CommandSource source = invocation.source();
        String[] args = invocation.arguments();
        if (args.length == 0) {
            source.sendMessage(Component.text(USAGE));
            return;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        if ("reload".equals(sub)) {
            if (!source.hasPermission(PERMISSION_RELOAD)) {
                source.sendMessage(Component.text("缺少 kurobridge.reload 权限"));
                return;
            }
            if (args.length != 1) {
                source.sendMessage(Component.text(USAGE));
                return;
            }
            reloadAction.accept(line -> source.sendMessage(Component.text(line)));
            return;
        }
        if ("broadcast".equals(sub)) {
            if (!source.hasPermission(PERMISSION_BROADCAST) && !source.hasPermission(PERMISSION_RELOAD)) {
                source.sendMessage(Component.text("缺少 kurobridge.broadcast 权限"));
                return;
            }
            if (args.length < 2) {
                source.sendMessage(Component.text("用法：/kurobridge broadcast <公告内容>"));
                return;
            }
            String message =
                    String.join(" ", Arrays.copyOfRange(args, 1, args.length)).trim();
            if (message.isEmpty()) {
                source.sendMessage(Component.text("用法：/kurobridge broadcast <公告内容>"));
                return;
            }
            String senderName = source instanceof Player player ? player.getUsername() : "CONSOLE";
            if (broadcastAction.broadcast(message, senderName, "info")) {
                source.sendMessage(Component.text("已投递系统广播至 KuroBridge 绑定频道"));
            } else {
                source.sendMessage(Component.text("KuroBridgePure 未启用，无法发送系统广播"));
            }
            return;
        }
        source.sendMessage(Component.text(USAGE));
    }

    @Override
    public List<String> suggest(Invocation invocation) {
        CommandSource source = invocation.source();
        String[] args = invocation.arguments();
        if (args.length <= 1) {
            String prefix = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
            List<String> suggestions = new ArrayList<>(2);
            if ("reload".startsWith(prefix) && source.hasPermission(PERMISSION_RELOAD)) {
                suggestions.add("reload");
            }
            if ("broadcast".startsWith(prefix)
                    && (source.hasPermission(PERMISSION_BROADCAST) || source.hasPermission(PERMISSION_RELOAD))) {
                suggestions.add("broadcast");
            }
            return suggestions;
        }
        return List.of();
    }

    @Override
    public boolean hasPermission(Invocation invocation) {
        CommandSource source = invocation.source();
        return source.hasPermission(PERMISSION_RELOAD) || source.hasPermission(PERMISSION_BROADCAST);
    }
}
