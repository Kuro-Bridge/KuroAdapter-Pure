// BusinessScheduler 的 Bukkit/Folia 实现：Folia 走 GlobalRegionScheduler，传统服走 BukkitScheduler
package com.kurobridge.pure.paper;

import com.kurobridge.pure.core.server.BusinessScheduler;
import java.util.logging.Level;
import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * 业务回调调度实现（对齐主仓 NodeRequestHandler 的主线程包装，并兼容 Folia 区域调度）：
 *
 * <ul>
 *   <li>Folia / Paper 1.20+（{@link Compat#foliaPresent()} 为真）：经 {@code GlobalRegionScheduler}
 *       投递，既满足 Folia 对全局命令/广播的线程约束，又避免触碰旧 {@code Bukkit.getScheduler()}；</li>
 *   <li>传统 Paper / Spigot / CraftBukkit：沿用 {@code Bukkit.getScheduler().runTask} 投递到主线程。</li>
 * </ul>
 */
public final class BukkitBusinessScheduler implements BusinessScheduler {

    private final JavaPlugin plugin;

    public BukkitBusinessScheduler(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public void dispatch(Runnable task) {
        try {
            if (Compat.foliaPresent()) {
                Compat.executeGlobal(plugin, task);
            } else {
                Bukkit.getScheduler().runTask(plugin, task);
            }
        } catch (RuntimeException schedulingFailed) {
            // 插件已 disable 等导致调度抛 IllegalPluginAccessException：warn + 丢弃。
            // disable 窗口内 onDisable 先行 close 1001，等待回执的对端由其自身 10s 超时兜底。
            plugin.getLogger().log(Level.WARNING, "调度业务回调到服务端主/全局线程失败（插件已 disable？），丢弃", schedulingFailed);
        }
    }
}
