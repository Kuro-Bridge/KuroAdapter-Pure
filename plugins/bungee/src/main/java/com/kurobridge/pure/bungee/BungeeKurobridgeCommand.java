// /kurobridge reload 命令壳（BungeeCord / Waterfall）
package com.kurobridge.pure.bungee;

import java.util.Collections;
import java.util.Locale;
import net.md_5.bungee.api.CommandSender;
import net.md_5.bungee.api.chat.TextComponent;
import net.md_5.bungee.api.plugin.Command;
import net.md_5.bungee.api.plugin.TabExecutor;

final class BungeeKurobridgeCommand extends Command implements TabExecutor {

    private static final String PERMISSION = "kurobridge.reload";
    private static final String USAGE = "用法：/kurobridge reload（重载配置：绑定频道/管理员表热更；token/ws/server.id 待重启生效）";

    private final KuroBridgeBungeePlugin plugin;

    BungeeKurobridgeCommand(KuroBridgeBungeePlugin plugin) {
        super("kurobridge", PERMISSION);
        this.plugin = plugin;
    }

    @Override
    public void execute(CommandSender sender, String[] args) {
        if (!sender.hasPermission(PERMISSION)) {
            sender.sendMessage(new TextComponent("缺少 kurobridge.reload 权限"));
            return;
        }
        if (args.length != 1 || !"reload".equals(args[0])) {
            sender.sendMessage(new TextComponent(USAGE));
            return;
        }
        plugin.performReload(line -> sender.sendMessage(new TextComponent(line)));
    }

    @Override
    public Iterable<String> onTabComplete(CommandSender sender, String[] args) {
        if (args.length == 1) {
            String prefix = args[0].toLowerCase(Locale.ROOT);
            if ("reload".startsWith(prefix)) {
                return Collections.singletonList("reload");
            }
        }
        return Collections.emptyList();
    }
}
