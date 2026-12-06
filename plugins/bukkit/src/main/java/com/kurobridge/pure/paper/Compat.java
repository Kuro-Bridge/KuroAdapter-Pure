package com.kurobridge.pure.paper;

import com.kurobridge.pure.core.business.TpsSampler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.regex.Pattern;
import org.bukkit.Bukkit;
import org.bukkit.Server;
import org.bukkit.plugin.Plugin;

/**
 * 运行期版本探测器（对齐主仓 ADR-038 universal 基线）：按「类/方法是否存在」把 API 断层显式化。
 *
 * <ul>
 *   <li>{@code AsyncChatEvent}（io.papermc.paper.event.player）：Paper 1.19+ 的现代聊天事件；
 *       缺席（1.12.2 ~ 1.18.2 / 纯 Spigot）→ 注册 {@link LegacyChatListener}（AsyncPlayerChatEvent）。
 *       刻意不双注册：现代服上挂 legacy 监听会把整服聊天管线降级（Paper 有全局告警）。</li>
 *   <li>{@code Component}（net.kyori.adventure.text）：Paper 1.16.5 起捆绑 Adventure；
 *       缺席（1.12.2 / 纯 Spigot）→ 广播走 {@code Bukkit.broadcastMessage(String)}。</li>
 *   <li>{@code Server.getTPS()}：Paper 系原生 1 分钟 TPS；缺席（纯 Spigot / CraftBukkit）
 *       或运行期抛出 {@code UnsupportedOperationException}（如 Folia）→ 回退到 {@link TpsSampler}
 *       轻量 20-tick 滑动窗口采样（零 {@code NoSuchMethodError}）。</li>
 *   <li>{@code Bukkit.getGlobalRegionScheduler()}：Folia（及 Paper 1.20+）全局区域调度器；
 *       存在时业务调度走 {@link GlobalSchedulerBridge}，避免 Folia 上调用旧 {@code Bukkit.getScheduler()}
 *       抛出 {@code UnsupportedOperationException}。</li>
 * </ul>
 *
 * <p>探测均零副作用，结果按服务器常驻类路径固定。
 */
public final class Compat {

    private static final boolean ASYNC_CHAT_EVENT_PRESENT = isPresent("io.papermc.paper.event.player.AsyncChatEvent");

    private static final boolean ADVENTURE_PRESENT = isPresent("net.kyori.adventure.text.Component");

    private static final boolean ADVANCEMENT_EVENT_PRESENT =
            isPresent("org.bukkit.event.player.PlayerAdvancementDoneEvent");

    private static final boolean FOLIA_SCHEDULER_PRESENT = hasMethod(Bukkit.class, "getGlobalRegionScheduler");

    private static final Method SERVER_GET_TPS = findMethod(Server.class, "getTPS");

    /** legacy 颜色码 §X / §xX（大小写通吃）。 */
    private static final Pattern LEGACY_COLOR = Pattern.compile("(?i)\u00a7[0-9A-FK-ORX]");

    /** 若运行期调用 Server.getTPS() 抛出 UnsupportedOperationException（如 Folia），置 true 永久降级。 */
    private static volatile boolean nativeTpsUnsupported;

    private Compat() {}

    public static boolean asyncChatEventPresent() {
        return ASYNC_CHAT_EVENT_PRESENT;
    }

    public static boolean adventurePresent() {
        return ADVENTURE_PRESENT;
    }

    /** 是否存在 Bukkit 进度完成事件（1.12+ 均存在，防御性探测）。 */
    public static boolean advancementEventPresent() {
        return ADVANCEMENT_EVENT_PRESENT;
    }

    /** 剥离 legacy § 颜色码（null 返回空串）。 */
    public static String stripLegacyColors(String text) {
        return text == null ? "" : LEGACY_COLOR.matcher(text).replaceAll("");
    }

    /** 是否存在 Folia 全局区域调度器（{@code Bukkit.getGlobalRegionScheduler()}）。 */
    public static boolean foliaPresent() {
        return FOLIA_SCHEDULER_PRESENT;
    }

    /** 服务端类路径是否声明了原生 {@code Server.getTPS()}。 */
    public static boolean nativeTpsPresent() {
        return SERVER_GET_TPS != null && !nativeTpsUnsupported;
    }

    /**
     * 读取当前 TPS：Paper 系优先走原生 {@code Server.getTPS()[0]}；纯 Spigot / CraftBukkit
     * 或运行期不支持 {@code getTPS()} 的服务端平滑回退到 {@code fallbackSampler}（无采样器时返回 0.0）。
     */
    public static double currentTps(TpsSampler fallbackSampler) {
        if (SERVER_GET_TPS != null && !nativeTpsUnsupported) {
            try {
                Object result = SERVER_GET_TPS.invoke(Bukkit.getServer());
                if (result instanceof double[]) {
                    double[] values = (double[]) result;
                    if (values.length > 0) {
                        return TpsSampler.clampTps(values[0]);
                    }
                }
            } catch (InvocationTargetException invoked) {
                if (invoked.getCause() instanceof UnsupportedOperationException) {
                    nativeTpsUnsupported = true;
                }
            } catch (ReflectiveOperationException ignored) {
                nativeTpsUnsupported = true;
            }
        }
        return fallbackSampler == null ? 0.0 : fallbackSampler.currentTps();
    }

    /** 投递单次任务到 Folia/Paper 全局区域调度器（仅在 {@link #foliaPresent()} 为真时调用）。 */
    public static void executeGlobal(Plugin plugin, Runnable task) {
        GlobalSchedulerBridge.execute(plugin, task);
    }

    /** 以每 tick 周期注册全局定时任务（仅在 {@link #foliaPresent()} 为真时调用）。 */
    public static void scheduleGlobalTick(Plugin plugin, Runnable tickTask) {
        GlobalSchedulerBridge.runAtFixedRate(plugin, tickTask, 1L, 1L);
    }

    private static boolean isPresent(String className) {
        try {
            Class.forName(className, false, Compat.class.getClassLoader());
            return true;
        } catch (ClassNotFoundException absent) {
            return false;
        }
    }

    private static boolean hasMethod(Class<?> owner, String methodName) {
        return findMethod(owner, methodName) != null;
    }

    private static Method findMethod(Class<?> owner, String methodName) {
        try {
            return owner.getMethod(methodName);
        } catch (NoSuchMethodException absent) {
            return null;
        }
    }

    /**
     * 独立嵌套类隔离 {@code GlobalRegionScheduler} 字节码引用：仅在 {@link #foliaPresent()} 为真时加载，
     * 避免 1.12.2 ~ 1.19.4 老服与纯 Spigot 上触发 {@code NoClassDefFoundError}。
     */
    private static final class GlobalSchedulerBridge {

        private GlobalSchedulerBridge() {}

        static void execute(Plugin plugin, Runnable task) {
            Bukkit.getGlobalRegionScheduler().execute(plugin, task);
        }

        static void runAtFixedRate(Plugin plugin, Runnable task, long initialDelayTicks, long periodTicks) {
            Bukkit.getGlobalRegionScheduler()
                    .runAtFixedRate(plugin, scheduledTask -> task.run(), initialDelayTicks, periodTicks);
        }
    }
}
