package com.mcserver.discordbot.bridge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SanitizeTest {

    @Test
    void stripsSectionSignAndAmpersandCodes() {
        String out = ChatBridge.sanitizeForMinecraft("\u00a7cred &lbold &4dark hello", 100);
        assertFalse(out.contains("\u00a7"));
        assertEquals("red bold dark hello", out);
    }

    @Test
    void stripsHexColourSequences() {
        assertEquals("hi", ChatBridge.sanitizeForMinecraft("\u00a7x\u00a7f\u00a70\u00a70\u00a70\u00a70\u00a70hi", 100));
    }

    @Test
    void stripsTrailingSectionSign() {
        assertEquals("hi", ChatBridge.sanitizeForMinecraft("hi\u00a7", 100));
    }

    @Test
    void replacesNewlines() {
        assertEquals("a b", ChatBridge.sanitizeForMinecraft("a\nb", 100));
    }

    @Test
    void truncatesLongInput() {
        String out = ChatBridge.sanitizeForMinecraft("x".repeat(500), 256);
        assertTrue(out.length() <= 257);
        assertTrue(out.endsWith("…"));
    }
}
