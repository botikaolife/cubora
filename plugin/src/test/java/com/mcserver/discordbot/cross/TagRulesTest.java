package com.mcserver.discordbot.cross;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class TagRulesTest {

    @Test
    void roleNamesLoseWhatMinecraftCannotDraw() {
        assertEquals("VIP", TagRules.label("💎 VIP"));
        assertEquals("Admin", TagRules.label("🛡️┃Admin"));
        assertEquals("Főnök", TagRules.label("👑 Főnök"));
        assertEquals("", TagRules.label("⭐⭐⭐"));
        assertEquals(16, TagRules.label("A".repeat(40)).length());
    }

    @Test
    void higherRolesSortFirstAndTeamsDiffer() {
        assertTrue(TagRules.team(10, "123456789012345678").compareTo(TagRules.team(2, "123456789012345679")) < 0);
        assertTrue(TagRules.team(500, "1").startsWith("cbr00"));
    }
}
