package com.kurobridge.pure.core.business;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

final class AdminTableTest {

    @Test
    void emptyTableDeniesEveryone() {
        AdminTable table = new AdminTable(List.of());
        assertFalse(table.isAdmin("100", "u1"));
        assertFalse(table.isAdmin(null, "u1"));
        assertFalse(table.isAdmin("100", null));
    }

    @Test
    void matchesChannelAndUser() {
        AdminTable table = new AdminTable(List.of(
                new PureConfig.AdminMapping("100", List.of("u1", "u2")),
                new PureConfig.AdminMapping("200", List.of("u3"))));

        assertTrue(table.isAdmin("100", "u1"));
        assertTrue(table.isAdmin("100", "u2"));
        assertFalse(table.isAdmin("100", "u3"));
        assertTrue(table.isAdmin("200", "u3"));
        assertFalse(table.isAdmin("300", "u1"));
    }

    @Test
    void duplicateChannelKeepsFirstMapping() {
        AdminTable table = new AdminTable(List.of(
                new PureConfig.AdminMapping("100", List.of("first")),
                new PureConfig.AdminMapping("100", List.of("second"))));

        assertTrue(table.isAdmin("100", "first"));
        assertFalse(table.isAdmin("100", "second"));
    }

    @Test
    void adminAllowAndDenyRulesSupportPrefixWildcardAndRegex() {
        PureConfig.AdminMapping limitedAdmin = new PureConfig.AdminMapping(
                "100",
                List.of("mod1"),
                List.of("whitelist *", "kick", "regex:^time\\s+(set|query)\\b"),
                List.of("whitelist remove", "op"));
        AdminTable table = new AdminTable(List.of(limitedAdmin));

        // Wildcard allow + prefix deny override
        assertTrue(table.canExecute("100", "mod1", "/whitelist add Steve"));
        assertTrue(table.canExecute("100", "mod1", "WHITELIST list"));
        assertFalse(table.canExecute("100", "mod1", "whitelist remove Steve"));

        // Word-boundary prefix allow
        assertTrue(table.canExecute("100", "mod1", "kick Steve"));
        assertFalse(table.canExecute("100", "mod1", "kickall"));

        // Regex allow
        assertTrue(table.canExecute("100", "mod1", "time set day"));
        assertFalse(table.canExecute("100", "mod1", "time add 100"));

        // Unlisted command denied
        assertFalse(table.canExecute("100", "mod1", "stop"));
    }

    @Test
    void publicAllowedGroupsAndGlobalDeniedInteractPredictably() {
        PureConfig.CommandGroup helperGroup = new PureConfig.CommandGroup(
                "helper", List.of("100"), List.of("h1"), List.of("say *", "tps"), List.of("say secret*"));
        PureConfig.CommandPolicyConfig policy =
                new PureConfig.CommandPolicyConfig(List.of("list", "tps"), List.of("stop", "op"), List.of(helperGroup));
        AdminTable table = new AdminTable(List.of(new PureConfig.AdminMapping("100", List.of("superadmin"))), policy);

        // Global deny blocks even superadmin, but respects word boundary (`op` does not block `open`)
        assertFalse(table.canExecute("100", "superadmin", "stop"));
        assertFalse(table.canExecute("100", "superadmin", "/OP Steve"));
        assertTrue(table.canExecute("100", "superadmin", "open menu"));

        // Named permission group
        assertTrue(table.canExecute("100", "h1", "say hello"));
        assertFalse(table.canExecute("100", "h1", "say secret message"));
        assertFalse(table.canExecute("200", "h1", "say hello"));

        // Ordinary guest can run publicAllowed only in bound channels
        assertTrue(table.canExecute("100", "guest", "list", true));
        assertTrue(table.canExecute("100", "guest", "/LIST uuids", true));
        assertFalse(table.canExecute("100", "guest", "listen", true));
        assertFalse(table.canExecute("100", "guest", "gamemode creative", true));
        assertFalse(table.canExecute("999", "guest", "list", false));
    }
}
