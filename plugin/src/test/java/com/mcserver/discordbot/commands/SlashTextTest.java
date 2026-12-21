package com.mcserver.discordbot.commands;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class SlashTextTest {

    @Test
    void textThatFitsIsReturnedUnchangedAndSilently() {
        List<String> warnings = new ArrayList<>();
        assertEquals("Member to kick", SlashText.fit("/kick option user", "Member to kick", warnings::add));
        String exactly100 = "x".repeat(100);
        assertEquals(exactly100, SlashText.fit("/a", exactly100, warnings::add));
        assertTrue(warnings.isEmpty());
    }

    @Test
    void textOverTheLimitIsCutAndNeverSilently() {
        List<String> warnings = new ArrayList<>();
        String cut = SlashText.fit("/ban option reason", "y".repeat(101), warnings::add);
        assertEquals(100, cut.length());
        assertTrue(cut.endsWith("…"));
        assertEquals(1, warnings.size());
        assertTrue(warnings.get(0).startsWith("/ban option reason:"), warnings.get(0));
        assertTrue(warnings.get(0).contains("101 characters"), warnings.get(0));
    }

    @Test
    void emptyTextGetsAVisibleFallbackAndAWarning() {
        for (String empty : new String[] {null, "", "   "}) {
            List<String> warnings = new ArrayList<>();
            assertEquals(SlashText.MISSING, SlashText.fit("/x", empty, warnings::add));
            assertEquals(1, warnings.size());
        }
    }

    @Test
    void fitsMatchesWhatDiscordAccepts() {
        assertTrue(SlashText.fits("ok"));
        assertTrue(SlashText.fits("x".repeat(100)));
        assertFalse(SlashText.fits("x".repeat(101)));
        assertFalse(SlashText.fits(""));
        assertFalse(SlashText.fits("  "));
        assertFalse(SlashText.fits(null));
    }
}
