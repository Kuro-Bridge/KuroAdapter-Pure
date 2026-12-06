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
}
