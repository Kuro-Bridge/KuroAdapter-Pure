// 玩家达成进度/成就事件桥接：过滤 recipes/* 配方解锁，兼容 Paper/Spigot 新旧版本 API 安全降级
package com.kurobridge.pure.paper;

import com.kurobridge.pure.core.business.BridgeRelay;
import java.lang.reflect.Method;
import java.util.Locale;
import net.kyori.adventure.text.Component;
import org.bukkit.NamespacedKey;
import org.bukkit.advancement.Advancement;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerAdvancementDoneEvent;

/**
 * 玩家进度/成就监听：
 *
 * <ul>
 *   <li>自动过滤 {@code recipes/*} 配方解锁进度，避免刷屏；</li>
 *   <li>Paper / Spigot 1.19+ 通过反射读取 {@code Advancement#getDisplay()}：尊重 {@code doesAnnounceToChat()}，
 *       提取展示标题与框类型（{@code task} / {@code goal} / {@code challenge}）；</li>
 *   <li>旧版服务端（1.12 ~ 1.18 无 {@code getDisplay()} API）安全降级：跳过 {@code root} 根进度，
 *       使用进度键名作为 {@code title}，{@code frameType} 置 {@code null}。</li>
 * </ul>
 */
public final class AdvancementListener implements Listener {

    private final BridgeRelay relay;

    public AdvancementListener(BridgeRelay relay) {
        this.relay = relay;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onAdvancementDone(PlayerAdvancementDoneEvent event) {
        Advancement advancement = event.getAdvancement();
        if (advancement == null) {
            return;
        }
        NamespacedKey key = advancement.getKey();
        String keyPath = key.getKey();
        String fullKey = key.toString();
        if (isRecipeAdvancement(keyPath, fullKey)) {
            return;
        }

        Object display = invokeNoArg(advancement, "getDisplay");
        String title = null;
        String frameType = null;

        if (display != null) {
            Object announce = invokeNoArg(display, "doesAnnounceToChat");
            if (announce instanceof Boolean && !((Boolean) announce).booleanValue()) {
                return;
            }
            title = extractTitle(display);
            frameType = extractFrameType(display);
        } else {
            // 1.12 ~ 1.18 无 AdvancementDisplay API：过滤噪音较高的 root 根进度，标题回退为键路径
            if ("root".equals(keyPath) || keyPath.endsWith("/root")) {
                return;
            }
        }

        if (title == null || title.isEmpty()) {
            title = keyPath;
        }
        relay.playerAdvancement(event.getPlayer().getName(), fullKey, title, frameType);
    }

    static boolean isRecipeAdvancement(String keyPath, String fullKey) {
        return keyPath.startsWith("recipes/") || fullKey.contains(":recipes/");
    }

    private static String extractTitle(Object display) {
        Object titleObj = invokeNoArg(display, "title");
        if (titleObj == null) {
            titleObj = invokeNoArg(display, "getTitle");
        }
        if (titleObj == null) {
            return null;
        }
        if (titleObj instanceof String) {
            return Compat.stripLegacyColors((String) titleObj).trim();
        }
        if (Compat.adventurePresent()) {
            String serialized = AdventureTitleHelper.trySerialize(titleObj);
            if (serialized != null) {
                return Compat.stripLegacyColors(serialized).trim();
            }
        }
        return null;
    }

    private static String extractFrameType(Object display) {
        Object frameObj = invokeNoArg(display, "frame");
        if (frameObj == null) {
            frameObj = invokeNoArg(display, "getType");
        }
        if (frameObj == null) {
            return null;
        }
        String raw = frameObj instanceof Enum<?>
                ? ((Enum<?>) frameObj).name().toLowerCase(Locale.ROOT)
                : frameObj.toString().toLowerCase(Locale.ROOT);
        if ("task".equals(raw) || "goal".equals(raw) || "challenge".equals(raw)) {
            return raw;
        }
        return null;
    }

    private static Object invokeNoArg(Object target, String methodName) {
        try {
            Method method = target.getClass().getMethod(methodName);
            return method.invoke(target);
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            return null;
        }
    }

    /** 隔离 Adventure Component 字节码引用，避免无 Adventure 老服触发 NoClassDefFoundError。 */
    private static final class AdventureTitleHelper {

        private AdventureTitleHelper() {}

        static String trySerialize(Object candidate) {
            if (candidate instanceof Component) {
                return PlainText.serialize((Component) candidate);
            }
            return null;
        }
    }
}
