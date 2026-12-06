package com.kurobridge.pure.core.business;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

final class ForwardRulesTest {

    @Test
    void directionalSwitchesControlEachDirectionIndependently() {
        ForwardRules gameOnly =
                ForwardRules.fromConfig(new PureConfig.ForwardConfig(true, false, Map.of(), List.of(), List.of()));
        assertTrue(gameOnly.shouldForward(ForwardRules.Context.gameToPlatform("100", "chat", "hi")));
        assertFalse(gameOnly.shouldForward(ForwardRules.Context.platformToGame("100", "chat", "hi")));

        ForwardRules platformOnly =
                ForwardRules.fromConfig(new PureConfig.ForwardConfig(false, true, Map.of(), List.of(), List.of()));
        assertFalse(platformOnly.shouldForward(ForwardRules.Context.gameToPlatform("100", "chat", "hi")));
        assertTrue(platformOnly.shouldForward(ForwardRules.Context.platformToGame("100", "chat", "hi")));
    }

    @Test
    void eventTypeSwitchesFilterSpecificEvents() {
        ForwardRules rules = ForwardRules.fromConfig(new PureConfig.ForwardConfig(
                true, true, Map.of("join", false, "death", false, "server_stop", false), List.of(), List.of()));

        assertTrue(rules.shouldForward(ForwardRules.Context.gameToPlatform("100", "chat", "hello")));
        assertFalse(rules.shouldForward(ForwardRules.Context.gameToPlatform("100", "join", null)));
        assertTrue(rules.shouldForward(ForwardRules.Context.gameToPlatform("100", "leave", null)));
        assertFalse(rules.shouldForward(ForwardRules.Context.gameToPlatform("100", "death", "fell")));
        assertTrue(rules.shouldForward(ForwardRules.Context.gameToPlatform(null, "server_start", null)));
        assertFalse(rules.shouldForward(ForwardRules.Context.gameToPlatform(null, "server_stop", null)));
        assertTrue(rules.shouldForward(ForwardRules.Context.gameToPlatform(null, "status", null)));
    }

    @Test
    void keywordAndRegexFiltersBlockMatchingContent() {
        ForwardRules rules = ForwardRules.fromConfig(new PureConfig.ForwardConfig(
                true, true, Map.of(), List.of("违禁词", "spam"), List.of("(?i)https?://\\S+", "^\\[AD\\]")));

        assertTrue(rules.shouldForward(ForwardRules.Context.gameToPlatform("100", "chat", "正常聊天消息")));
        assertFalse(rules.shouldForward(ForwardRules.Context.gameToPlatform("100", "chat", "这里有违禁词哦")));
        assertFalse(rules.shouldForward(ForwardRules.Context.platformToGame("100", "chat", "this is spam message")));
        assertFalse(rules.shouldForward(
                ForwardRules.Context.platformToGame("100", "chat", "visit HTTPS://example.com now")));
        assertFalse(rules.shouldForward(ForwardRules.Context.gameToPlatform("100", "chat", "[AD] 免费领钻石")));
        assertTrue(rules.shouldForward(ForwardRules.Context.gameToPlatform("100", "join", null)));
    }
}
