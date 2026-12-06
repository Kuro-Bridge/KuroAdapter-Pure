// 纯文本规整工具：剥离 Minecraft § 色码与空值兜底（对齐插件端 DeathListener / 命令输出语义）
package com.kurobridge.pure.mod.common;

import java.util.regex.Pattern;

/** 文本清洗工具（无平台依赖）。 */
public final class TextFormat {

    /** legacy 颜色与格式码 §0-§9 / §a-§f / §k-§o / §r / §x（大小写通吃）。 */
    private static final Pattern LEGACY_COLOR = Pattern.compile("(?i)\u00a7[0-9A-FK-ORX]");

    private TextFormat() {}

    /** 剥离 {@code §} 颜色/格式码；输入为 {@code null} 时返回空串。 */
    public static String stripLegacyColors(String input) {
        if (input == null || input.isEmpty()) {
            return "";
        }
        return LEGACY_COLOR.matcher(input).replaceAll("");
    }

    /** 规整死亡消息：剥离 {@code §} 色码，空值兜底空串。 */
    public static String cleanDeathMessage(String rawDeathMessage) {
        return stripLegacyColors(rawDeathMessage);
    }
}
