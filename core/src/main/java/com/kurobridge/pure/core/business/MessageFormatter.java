// 平台→游戏消息展示格式化器：支持 {prefix}/{channel}/{sender}/{content} 与 &/&#RRGGBB 颜色代码
package com.kurobridge.pure.core.business;

import com.kurobridge.pure.core.protocol.message.PlatformChatBody;
import java.util.Objects;

/**
 * 平台→游戏消息展示格式化器（零平台 API，可独立单元测试）：
 *
 * <ul>
 *   <li>支持占位符：{@code {prefix}}、{@code {channel}}、{@code {sender}}、{@code {content}}；</li>
 *   <li>单遍扫描替换占位符，避免 {@code sender} 中包含 {@code {content}} 时被二次展开；</li>
 *   <li>仅对模板字面量与 {@code prefix} 执行 {@code &} / {@code &#RRGGBB} 颜色码转换（转换为
 *       {@code §} / {@code §x§R§R§G§G§B§B}），绝不转换群友输入的 {@code sender} / {@code content}，
 *       防止颜色码注入。</li>
 * </ul>
 */
public final class MessageFormatter {

    private static final char SECTION_SIGN = '\u00A7';

    private final String renderedPrefix;
    private final String renderedTemplate;

    private MessageFormatter(String renderedPrefix, String renderedTemplate) {
        this.renderedPrefix = renderedPrefix;
        this.renderedTemplate = renderedTemplate;
    }

    /** 按配置构造格式化器（热重载时重建实例并原子替换）。 */
    public static MessageFormatter fromConfig(PureConfig.DisplayConfig config) {
        PureConfig.DisplayConfig effective = config == null ? PureConfig.DisplayConfig.defaults() : config;
        String prefix = effective.translateColorCodes() ? translateColorCodes(effective.prefix()) : effective.prefix();
        String template = effective.translateColorCodes()
                ? translateColorCodes(effective.platformChatFormat())
                : effective.platformChatFormat();
        return new MessageFormatter(prefix, template);
    }

    /** 缺省格式化器：{@code <sender> content}（向后兼容旧行为）。 */
    public static MessageFormatter defaults() {
        return fromConfig(PureConfig.DisplayConfig.defaults());
    }

    /** 格式化平台聊天消息。 */
    public String formatPlatformChat(PlatformChatBody body) {
        Objects.requireNonNull(body, "body");
        return formatPlatformChat(body.channel(), body.sender(), body.content());
    }

    /** 按字段格式化平台聊天消息（单遍扫描，防占位符二次展开）。 */
    public String formatPlatformChat(String channel, String sender, String content) {
        String safeChannel = channel == null ? "" : channel;
        String safeSender = sender == null ? "" : sender;
        String safeContent = content == null ? "" : content;

        String template = this.renderedTemplate;
        int len = template.length();
        StringBuilder out = new StringBuilder(len + safeSender.length() + safeContent.length() + 16);
        int i = 0;
        while (i < len) {
            char ch = template.charAt(i);
            if (ch == '{') {
                if (template.startsWith("{prefix}", i)) {
                    out.append(renderedPrefix);
                    i += "{prefix}".length();
                    continue;
                }
                if (template.startsWith("{channel}", i)) {
                    out.append(safeChannel);
                    i += "{channel}".length();
                    continue;
                }
                if (template.startsWith("{sender}", i)) {
                    out.append(safeSender);
                    i += "{sender}".length();
                    continue;
                }
                if (template.startsWith("{content}", i)) {
                    out.append(safeContent);
                    i += "{content}".length();
                    continue;
                }
            }
            out.append(ch);
            i++;
        }
        return out.toString();
    }

    /**
     * 转换 Minecraft {@code &} 颜色码与 {@code &#RRGGBB} 十六进制颜色码为 {@code §} 序列：
     * <ul>
     *   <li>{@code &#RRGGBB} → {@code §x§R§R§G§G§B§B}（Paper/Velocity Adventure LegacySerializer 与
     *       BungeeCord TextComponent 均原生支持）；</li>
     *   <li>{@code &[0-9a-fA-Fk-oK-OrR]} → {@code §<lower>}；</li>
     *   <li>其余 {@code &} 字符原样保留（如 {@code Tom & Jerry}）。</li>
     * </ul>
     */
    public static String translateColorCodes(String input) {
        if (input == null || input.isEmpty() || input.indexOf('&') < 0) {
            return input == null ? "" : input;
        }
        int len = input.length();
        StringBuilder out = new StringBuilder(len + 16);
        int i = 0;
        while (i < len) {
            char ch = input.charAt(i);
            if (ch == '&' && i + 1 < len) {
                char next = input.charAt(i + 1);
                if (next == '#' && i + 7 < len && isHex6(input, i + 2)) {
                    out.append(SECTION_SIGN).append('x');
                    for (int k = 0; k < 6; k++) {
                        out.append(SECTION_SIGN).append(Character.toLowerCase(input.charAt(i + 2 + k)));
                    }
                    i += 8;
                    continue;
                }
                if (isLegacyColorCode(next)) {
                    out.append(SECTION_SIGN).append(Character.toLowerCase(next));
                    i += 2;
                    continue;
                }
            }
            out.append(ch);
            i++;
        }
        return out.toString();
    }

    private static boolean isHex6(String s, int offset) {
        for (int k = 0; k < 6; k++) {
            char c = s.charAt(offset + k);
            boolean hex = (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F');
            if (!hex) {
                return false;
            }
        }
        return true;
    }

    private static boolean isLegacyColorCode(char c) {
        return (c >= '0' && c <= '9')
                || (c >= 'a' && c <= 'f')
                || (c >= 'A' && c <= 'F')
                || (c >= 'k' && c <= 'o')
                || (c >= 'K' && c <= 'O')
                || c == 'r'
                || c == 'R';
    }
}
