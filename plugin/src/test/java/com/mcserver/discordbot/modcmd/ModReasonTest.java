package com.mcserver.discordbot.modcmd;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;

class ModReasonTest {
    @Test void blankBecomesDefault() {
        assertEquals(ModReason.NONE, ModReason.clean("   \n\t ", 512).text());
        assertEquals(ModReason.NONE, ModReason.clean(null, 512).text());
    }
    @Test void controlCharactersAndRunsOfSpacesCollapse() {
        assertEquals("a b c", ModReason.clean("  a\u0000b \n\n c ", 512).text());
    }
    @Test void exactlyAtTheLimitIsAccepted() {
        assertTrue(ModReason.clean("x".repeat(512), 512).ok());
    }
    @Test void oneOverIsRefusedWithBothNumbersAndNotCut() {
        ModReason.Result r = ModReason.clean("x".repeat(513), 512);
        assertFalse(r.ok());
        assertNull(r.text());
        assertTrue(r.error().contains("513") && r.error().contains("512"));
    }
    @Test void limitCountsTheCleanedText() {
        assertTrue(ModReason.clean("x" + " ".repeat(600) + "y", 512).ok());
    }
    @Test void warnLimitIsLargerThanAudit() {
        assertTrue(ModReason.WARN_MAX > ModReason.AUDIT_MAX);
        assertTrue(ModReason.clean("x".repeat(1000), ModReason.WARN_MAX).ok());
        assertFalse(ModReason.clean("x".repeat(1001), ModReason.WARN_MAX).ok());
    }
    @Test void zeroLimitIsAProgrammingError() {
        assertThrows(IllegalArgumentException.class, () -> ModReason.clean("a", 0));
    }
}
