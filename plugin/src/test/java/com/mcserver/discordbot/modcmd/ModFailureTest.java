package com.mcserver.discordbot.modcmd;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;

class ModFailureTest {
    @Test void knownCodesGetASentence() {
        assertTrue(ModFailure.describe(50013, "50013: Missing Permissions").contains("highest role"));
        assertTrue(ModFailure.describe(10026, "x").contains("isn't banned"));
        assertTrue(ModFailure.describe(10007, "x").contains("isn't in this server"));
        assertTrue(ModFailure.describe(50035, "x").contains("512"));
    }
    @Test void unknownCodeKeepsTheMessageButCutsIt() {
        assertEquals("That action failed: boom", ModFailure.describe(0, "boom"));
        String s = ModFailure.describe(0, "y".repeat(500));
        assertTrue(s.length() <= "That action failed: ".length() + 200);
        assertTrue(s.endsWith("\u2026"));
    }
    @Test void missingMessage() {
        assertTrue(ModFailure.describe(0, null).contains("no reason"));
        assertTrue(ModFailure.describe(0, "  ").contains("no reason"));
    }
}
