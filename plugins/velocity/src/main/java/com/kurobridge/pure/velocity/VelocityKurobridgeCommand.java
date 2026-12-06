// /kurobridge reload 命令壳（Velocity 3.x）
package com.kurobridge.pure.velocity;

import com.velocitypowered.api.command.SimpleCommand;
import java.util.List;
import java.util.Locale;
import net.kyori.adventure.text.Component;

final class VelocityKurobridgeCommand implements SimpleCommand {

    private static final String PERMISSION = "kurobridge.reload";
    private static final String USAGE = "用法：/kurobridge reload（重载配置：绑定频道/管理员表热更；token/ws/server.id 待重启生效）";

    private final KuroBridgeVelocityPlugin plugin;

    VelocityKurobridgeCommand(KuroBridgeVelocityPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public void execute(Invocation invocation) {
        if (!hasPermission(invocation)) {
            invocation.source().sendMessage(Component.text("缺少 kurobridge.reload 权限"));
            return;
        }
        String[] args = invocation.arguments();
        if (args.length != 1 || !"reload".equals(args[0])) {
            invocation.source().sendMessage(Component.text(USAGE));
            return;
        }
        plugin.performReload(line -> invocation.source().sendMessage(Component.text(line)));
    }

    @Override
    public List<String> suggest(Invocation invocation) {
        String[] args = invocation.arguments();
        if (args.length == 0) {
            return List.of("reload");
        }
        if (args.length == 1 && "reload".startsWith(args[0].toLowerCase(Locale.ROOT))) {
            return List.of("reload");
        }
        return List.of();
    }

    @Override
    public boolean hasPermission(Invocation invocation) {
        return invocation.source().hasPermission(PERMISSION);
    }
}
