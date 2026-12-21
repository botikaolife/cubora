package com.mcserver.discordbot.game.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class LoreWrapTest {

    @Test
    void wrapsAtWordBoundariesAndRepeatsTheColour() {
        List<String> lines = LoreWrap.wrap("\u00a77one two three four", 9);
        assertEquals(List.of("\u00a77one two", "\u00a77three", "\u00a77four"), lines);
    }

    @Test
    void noLineIsLongerThanTheWidthExceptOneLongWord() {
        for (String line : LoreWrap.wrap("aa bb cc dd ee ff gg hh", 8)) assertTrue(line.length() <= 8, line);
        assertEquals(List.of("supercalifragilistic"), LoreWrap.wrap("supercalifragilistic", 5));
    }

    @Test
    void emptyAndExtraSpacesAreHarmless() {
        assertEquals(List.of(), LoreWrap.wrap("", 10));
        assertEquals(List.of("a b"), LoreWrap.wrap("a   b", 10));
    }
}
