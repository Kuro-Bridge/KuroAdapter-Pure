// /kurobridge 命令壳：plugin.yml 声明命令（经典注册），reload 逻辑在插件主类
package com.kurobridge.pure.paper;

import com.kurobridge.pure.KuroBridgePurePlugin;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;

/**
 * /kurobridge 命令（支持 {@code reload} 与 {@code broadcast <消息>} 子命令）。
 *
 * <p>注册方式（对齐主仓 ADR-038 universal 化）：经典 plugin.yml 的 commands 块声明
 * （全版本可用，1.12.2 ~ 26.3），主类 onEnable 经 getCommand(...).setExecutor/setTabCompleter
 * 挂载本类。onCommand 由 Bukkit 主线程同步派发（重载与广播全程主线程安全）。
 */
public final class KurobridgeCommand implements CommandExecutor, TabCompleter {

    private static final String PERMISSION_RELOAD = "kurobridge.reload";
    private static final String PERMISSION_BROADCAST = "kurobridge.broadcast";
    private static final String USAGE =
            "用法：/kurobridge reload | /kurobridge broadcast <公告内容>（受 forward.events.broadcast 开关控制）";

    private final KuroBridgePurePlugin plugin;

    public KurobridgeCommand(KuroBridgePurePlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            sender.sendMessage(USAGE);
            return true;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        if ("reload".equals(sub)) {
            if (!sender.hasPermission(PERMISSION_RELOAD)) {
                sender.sendMessage("缺少 kurobridge.reload 权限");
                return true;
            }
            if (args.length != 1) {
                sender.sendMessage(USAGE);
                return true;
            }
            plugin.performKurobridgeReload(sender);
            return true;
        }
        if ("broadcast".equals(sub)) {
            if (!sender.hasPermission(PERMISSION_BROADCAST) && !sender.hasPermission(PERMISSION_RELOAD)) {
                sender.sendMessage("缺少 kurobridge.broadcast 权限");
                return true;
            }
            if (args.length < 2) {
                sender.sendMessage("用法：/kurobridge broadcast <公告内容>");
                return true;
            }
            String message =
                    String.join(" ", Arrays.copyOfRange(args, 1, args.length)).trim();
            if (message.isEmpty()) {
                sender.sendMessage("用法：/kurobridge broadcast <公告内容>");
                return true;
            }
            if (plugin.broadcastToPlatform(message, sender.getName(), "info")) {
                sender.sendMessage("已投递系统广播至 KuroBridge 绑定频道");
            } else {
                sender.sendMessage("KuroBridgePure 未启用，无法发送系统广播");
            }
            return true;
        }
        sender.sendMessage(USAGE);
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            String prefix = args[0].toLowerCase(Locale.ROOT);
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
