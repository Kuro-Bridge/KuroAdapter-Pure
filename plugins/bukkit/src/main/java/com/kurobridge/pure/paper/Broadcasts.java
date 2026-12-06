package com.kurobridge.pure.paper;

import org.bukkit.Bukkit;

/**
 * 广播的跨版本分发（对齐主仓 ADR-038 universal 基线）：Adventure 可用（Paper 1.16.5+）走
 * {@code Bukkit.broadcast(Component)}（经 LegacyComponentSerializer 解析 {@code §} 与
 * {@code §x§R§R§G§G§B§B} 十六进制色），否则（1.12.2）回退 {@code Bukkit.broadcastMessage(String)}。
 *
 * <p>Component / Serializer 调用点隔离在 {@link ComponentPath} 与 {@link LegacySerializerHolder}——
 * 无 Adventure 的服务器永不加载这些类，广播主路径（本类）零 Adventure 引用。
 */
public final class Broadcasts {

    private Broadcasts() {}

    @SuppressWarnings("deprecation") // broadcastMessage：1.12.2（无 Adventure）回退路径，26.3 仍存留
    public static void broadcast(String message) {
        if (Compat.adventurePresent()) {
            ComponentPath.broadcast(message);
            return;
        }
        Bukkit.broadcastMessage(message);
    }

    /** Adventure 广播路径：独立类，静态初始化只烧自己。 */
    private static final class ComponentPath {
        private static void broadcast(String message) {
            Bukkit.broadcast(deserialize(message));
        }

        private static net.kyori.adventure.text.Component deserialize(String message) {
            if (message == null || message.indexOf('\u00A7') < 0) {
                return net.kyori.adventure.text.Component.text(message == null ? "" : message);
            }
            try {
                return LegacySerializerHolder.SERIALIZER.deserialize(message);
            } catch (Throwable serializerUnavailable) {
                return net.kyori.adventure.text.Component.text(message);
            }
        }
    }

    /** LegacyComponentSerializer 独立持有者：避免极老/精简 Adventure 缺序列化器时拖垮 ComponentPath。 */
    private static final class LegacySerializerHolder {
        static final net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer SERIALIZER =
                net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.builder()
                        .character('\u00A7')
                        .hexColors()
                        .useUnusualXRepeatedCharacterHexFormat()
                        .build();
    }
}
