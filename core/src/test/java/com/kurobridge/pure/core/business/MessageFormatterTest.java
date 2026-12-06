package com.kurobridge.pure.core.business;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.kurobridge.pure.core.protocol.message.PlatformChatBody;
import org.junit.jupiter.api.Test;

final class MessageFormatterTest {

    @Test
    void defaultsRenderLegacyAngleBracketFormat() {
        MessageFormatter formatter = MessageFormatter.defaults();
        assertEquals("<Alice> hello", formatter.formatPlatformChat(new PlatformChatBody("100", "Alice", "hello")));
    }

    @Test
    void rendersPrefixChannelSenderContentAndColorCodes() {
        PureConfig.DisplayConfig config =
                new PureConfig.DisplayConfig("&6[QQ] ", "{prefix}&7[{channel}] &#FF5500{sender}&r: {content}", true);
        MessageFormatter formatter = MessageFormatter.fromConfig(config);

        String actual = formatter.formatPlatformChat(new PlatformChatBody("12345", "Alice", "hi there"));
        assertEquals(
                "\u00A76[QQ] \u00A77[12345] \u00A7x\u00A7f\u00A7f\u00A75\u00A75\u00A70\u00A70Alice\u00A7r: hi there",
                actual);
    }

    @Test
    void disablesColorTranslationWhenConfiguredFalse() {
        PureConfig.DisplayConfig config = new PureConfig.DisplayConfig("&a[QQ] ", "{prefix}{sender}: {content}", false);
        MessageFormatter formatter = MessageFormatter.fromConfig(config);

        assertEquals(
                "&a[QQ] Alice: &chello", formatter.formatPlatformChat(new PlatformChatBody("100", "Alice", "&chello")));
    }

    @Test
    void preventsColorInjectionAndDoublePlaceholderExpansionFromUserInput() {
        PureConfig.DisplayConfig config =
                new PureConfig.DisplayConfig("&b[Bridge] ", "{prefix}<{sender}> {content}", true);
        MessageFormatter formatter = MessageFormatter.fromConfig(config);

        String actual = formatter.formatPlatformChat(new PlatformChatBody("100", "&c{content}", "&4boom &k{sender}"));
        assertEquals("\u00A7b[Bridge] <&c{content}> &4boom &k{sender}", actual);
    }

    @Test
    void preservesLiteralAmpersandsThatAreNotColorCodes() {
        assertEquals("Tom & Jerry &z &#12345G", MessageFormatter.translateColorCodes("Tom & Jerry &z &#12345G"));
    }
}
