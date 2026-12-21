package com.mcserver.discordbot.support;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class SupportTextTest {

    @Test
    void plainTextPassesThroughTrimmed() {
        var c = SupportText.clean("  Add a /back menu  ", 1000, "suggestion");
        assertTrue(c.ok());
        assertEquals("Add a /back menu", c.text());
    }

    @Test
    void blankOrMissingIsRefusedByName() {
        assertEquals("Please include your suggestion.", SupportText.clean("   \n \t ", 1000, "suggestion").error());
        assertEquals("Please include your report reason.", SupportText.clean(null, 1000, "report reason").error());
        assertEquals("Please include your text.", SupportText.clean("", 10, " ").error());
    }

    @Test
    void tooLongIsRefusedNotCutAndNamesBothNumbers() {
        var c = SupportText.clean("x".repeat(1001), 1000, "suggestion");
        assertFalse(c.ok());
        assertNull(c.text());
        assertTrue(c.error().contains("1001") && c.error().contains("1000"), c.error());
        assertTrue(SupportText.clean("x".repeat(1000), 1000, "suggestion").ok());
    }

    @Test
    void lengthCountsCharactersNotUtf16Units() {
        String emoji = "\uD83D\uDE00".repeat(5); // 5 characters, 10 chars in Java
        assertTrue(SupportText.clean(emoji, 5, "text").ok());
        assertFalse(SupportText.clean(emoji, 4, "text").ok());
    }

    @Test
    void controlCharactersAreDroppedAndTabsBecomeSpaces() {
        assertEquals("a b c", SupportText.clean("a\tb\u0000 c\u0007", 100, "text").text());
    }

    @Test
    void blankLineRunsCollapseAndLineEndingsAreNormalised() {
        assertEquals("one\n\ntwo\nthree", SupportText.clean("one\r\n\r\n\r\n\r\ntwo\r\n  three  \n\n", 100, "text").text());
    }

    @Test
    void massMentionsAreBrokenInAnyCase() {
        String text = SupportText.clean("hi @everyone and @HERE and @Here", 100, "text").text();
        assertFalse(text.contains("@everyone") || text.toLowerCase().contains("@here"), text);
        assertEquals("hi @\u200Beveryone and @\u200BHERE and @\u200BHere", text);
        assertEquals("mail me@heretic.org", SupportText.clean("mail me@heretic.org", 100, "t").text()
                .replace("\u200B", ""));
    }

    @Test
    void defuseOnlyTouchesMassMentions() {
        assertEquals("<@123> and @role", SupportText.defuse("<@123> and @role"));
        assertEquals("", SupportText.defuse(null));
    }

    @Test
    void aBadLimitIsAProgrammingError() {
        assertThrows(IllegalArgumentException.class, () -> SupportText.clean("x", 0, "t"));
    }
}
