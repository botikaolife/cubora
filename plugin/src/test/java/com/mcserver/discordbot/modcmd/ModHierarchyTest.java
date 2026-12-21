package com.mcserver.discordbot.modcmd;

import static com.mcserver.discordbot.modcmd.ModHierarchy.Denial.*;
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;

class ModHierarchyTest {
    @Test void selfFirst() { assertEquals(SELF, ModHierarchy.check(true, true, true, true, true)); }
    @Test void thenTheBot() { assertEquals(BOT, ModHierarchy.check(false, true, true, true, true)); }
    @Test void authorMustOutrankUnlessAdministrator() {
        assertEquals(AUTHOR_BELOW, ModHierarchy.check(false, false, false, false, true));
        assertNull(ModHierarchy.check(false, false, true, false, true));
        assertNull(ModHierarchy.check(false, false, false, true, true));
    }
    @Test void botMustOutrankEvenForAnAdministrator() {
        assertEquals(BOT_BELOW, ModHierarchy.check(false, false, true, true, false));
    }
    @Test void everyDenialHasAMessage() {
        for (ModHierarchy.Denial d : ModHierarchy.Denial.values()) assertFalse(d.message().isBlank());
    }
    @Test void roleProblems() {
        assertNull(ModHierarchy.roleProblem("Member", 1, false, false));
        assertTrue(ModHierarchy.roleProblem("Member", 2, false, false).contains("2 roles"));
        assertTrue(ModHierarchy.roleProblem("@everyone", 1, true, false).contains("everyone"));
        assertTrue(ModHierarchy.roleProblem("Booster", 1, false, true).contains("managed"));
    }
}
