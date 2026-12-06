// BusinessScheduler 的 BungeeCord 实现：投递至代理异步任务池，避免阻塞 WS I/O 线程
package com.kurobridge.pure.bungee;

import com.kurobridge.pure.core.server.BusinessScheduler;
import java.util.logging.Level;
import net.md_5.bungee.api.plugin.Plugin;

final class BungeeBusinessScheduler implements BusinessScheduler {

    private final Plugin plugin;

    BungeeBusinessScheduler(Plugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public void dispatch(Runnable task) {
        try {
            plugin.getProxy().getScheduler().runAsync(plugin, task);
        } catch (RuntimeException schedulingFailed) {
            plugin.getLogger().log(Level.WARNING, "调度业务回调到 Bungee 任务池失败，丢弃", schedulingFailed);
        }
    }
}
