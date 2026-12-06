// 转发规则：平台↔游戏双向的转发判定（方向开关 + 事件类型开关 + 关键词/正则内容过滤）
package com.kurobridge.pure.core.business;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * 转发判定接口：基于方向、频道、事件类型与文本内容决定是否放行。
 */
public interface ForwardRules {

    enum Direction {
        GAME_TO_PLATFORM,
        PLATFORM_TO_GAME
    }

    /** 转发判定上下文。 */
    final class Context {

        private final Direction direction;
        private final String channel;
        private final String eventType;
        private final String content;

        public Context(Direction direction, String channel, String eventType, String content) {
            this.direction = Objects.requireNonNull(direction, "direction");
            this.channel = channel;
            this.eventType = eventType;
            this.content = content;
        }

        public static Context gameToPlatform(String channel, String eventType, String content) {
            return new Context(Direction.GAME_TO_PLATFORM, channel, eventType, content);
        }

        public static Context platformToGame(String channel, String eventType, String content) {
            return new Context(Direction.PLATFORM_TO_GAME, channel, eventType, content);
        }

        public Direction direction() {
            return direction;
        }

        public String channel() {
            return channel;
        }

        public String eventType() {
            return eventType;
        }

        public String content() {
            return content;
        }
    }

    /** 按完整上下文判定是否放行转发。 */
    boolean shouldForward(Context context);

    /** 兼容旧签名：平台→游戏聊天方向是否放行。 */
    default boolean shouldForwardToGame(String channel) {
        return shouldForward(Context.platformToGame(channel, "chat", null));
    }

    /** 兼容旧签名：游戏→平台聊天方向是否放行。 */
    default boolean shouldForwardToPlatform(String channel) {
        return shouldForward(Context.gameToPlatform(channel, "chat", null));
    }

    /** 玩家被踢出/封禁时是否抑制紧随其后的普通 leave 事件（默认 true）。 */
    default boolean suppressLeaveOnKick() {
        return true;
    }

    /** 由配置构建不可变转发规则（正则在构建期预编译）。 */
    static ForwardRules fromConfig(PureConfig.ForwardConfig config) {
        return new ConfiguredForwardRules(config == null ? PureConfig.ForwardConfig.defaults() : config);
    }

    /** 全部放行规则（默认策略）。 */
    static ForwardRules allowAll() {
        return fromConfig(PureConfig.ForwardConfig.defaults());
    }

    /** 兼容保留常量（等同 {@link #allowAll()}；生产装配请使用 {@link #fromConfig}）。 */
    ForwardRules EMPTY = allowAll();

    /** 基于 {@link PureConfig.ForwardConfig} 的标准转发规则实现。 */
    final class ConfiguredForwardRules implements ForwardRules {

        private final PureConfig.ForwardConfig config;
        private final List<Pattern> compiledRegexes;

        ConfiguredForwardRules(PureConfig.ForwardConfig config) {
            this.config = Objects.requireNonNull(config, "config");
            List<Pattern> patterns = new ArrayList<>(config.regexes().size());
            for (String regex : config.regexes()) {
                patterns.add(Pattern.compile(regex));
            }
            this.compiledRegexes = Collections.unmodifiableList(patterns);
        }

        @Override
        public boolean shouldForward(Context context) {
            Objects.requireNonNull(context, "context");
            if (context.direction() == Direction.GAME_TO_PLATFORM && !config.gameToPlatform()) {
                return false;
            }
            if (context.direction() == Direction.PLATFORM_TO_GAME && !config.platformToGame()) {
                return false;
            }
            if (context.eventType() != null && !config.isEventEnabled(context.eventType())) {
                return false;
            }
            String content = context.content();
            if (content != null && !content.isEmpty()) {
                for (String keyword : config.keywords()) {
                    if (content.contains(keyword)) {
                        return false;
                    }
                }
                for (Pattern pattern : compiledRegexes) {
                    if (pattern.matcher(content).find()) {
                        return false;
                    }
                }
            }
            return true;
        }

        @Override
        public boolean suppressLeaveOnKick() {
            return config.suppressLeaveOnKick();
        }
    }
}
