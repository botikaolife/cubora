package com.mcserver.discordbot.setup;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Session 10B2b: the preflight fields of the preview stay inside Discord's 1024-character field limit. */
class PreflightViewTest {

    @Test
    void emptyListSaysNone() {
        assertEquals("None", PreflightView.bullets("•", List.of(), 900));
    }

    @Test
    void shortListIsOneBulletPerLineAndNothingIsLeftOut() {
        String text = PreflightView.bullets("❌", List.of("one", "two"), 900);
        assertEquals("❌ one\n❌ two", text);
        assertFalse(text.contains("more"));
    }

    @Test
    void longListIsCutByWholeLinesAndCountsTheRest() {
        List<String> items = new ArrayList<>();
        for (int i = 0; i < 40; i++) items.add("Role Number" + i + " will be made without Kick Members, because I don't have it myself.");
        String text = PreflightView.bullets("•", items, PreflightView.FIELD_MAX);
        assertTrue(text.length() <= PreflightView.FIELD_MAX, "length " + text.length());
        assertTrue(text.length() <= 1024);
        int shown = text.split("\n").length - 1;
        assertTrue(shown > 0 && shown < 40);
        assertTrue(text.endsWith("…and " + (40 - shown) + " more"), text);
        for (String line : text.split("\n")) {
            if (!line.startsWith("…")) assertTrue(line.endsWith("myself."), "no line is cut in the middle: " + line);
        }
    }

    @Test
    void singleHugeItemIsCutAndStillFits() {
        List<String> items = List.of("x".repeat(5000), "y");
        String text = PreflightView.bullets("•", items, 100);
        assertTrue(text.length() <= 100 + 30);
        assertTrue(text.endsWith("…and 1 more"));
    }

    @Test
    void oneLongItemAloneIsCutToTheLineLimit() {
        String text = PreflightView.bullets("•", List.of("x".repeat(5000)), PreflightView.FIELD_MAX);
        assertTrue(text.length() <= PreflightView.FIELD_MAX);
        assertTrue(text.endsWith("…"));
    }

    @Test
    void lastItemThatFitsWholeIsNotReplacedByAMoreLine() {
        String text = PreflightView.bullets("•", List.of("aaaa", "bbbb"), 25);
        assertEquals("• aaaa\n• bbbb", text);
    }
}
