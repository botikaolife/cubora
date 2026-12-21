package com.mcserver.discordbot.game.protect;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class ProtectRulesTest {

    @Test
    void missingValuesAreTheDefaultsWithNoProblem() {
        var p = ProtectRules.parse(null, null, null);
        assertEquals(ProtectSettings.defaults(), p.settings());
        assertTrue(p.problems().isEmpty());
        assertEquals(16, p.settings().radius());
        assertEquals(Set.of(ProtectAction.BREAK, ProtectAction.PLACE), p.settings().actions());
    }

    @Test
    void radiusBoundsAreInclusiveAndBadValuesFallBackAndAreNamed() {
        assertEquals(0, ProtectRules.parse(0, null, null).settings().radius());
        assertEquals(512, ProtectRules.parse(512, null, null).settings().radius());
        assertEquals(8, ProtectRules.parse(8.0, null, null).settings().radius());
        for (Object bad : new Object[]{-1, 513, 2.5, "16", true, Double.NaN}) {
            var p = ProtectRules.parse(bad, null, null);
            assertEquals(16, p.settings().radius(), String.valueOf(bad));
            assertEquals(1, p.problems().size(), String.valueOf(bad));
            assertTrue(p.problems().get(0).startsWith("radius"));
        }
    }

    @Test
    void worldsAreLowerCasedSortedAndBadEntriesNamedByNumber() {
        var p = ProtectRules.parse(null, List.of("World_Nether", " world ", 5, "", "world"), null);
        assertEquals(Set.of("world", "world_nether"), p.settings().worlds());
        assertEquals(2, p.problems().size());
        assertTrue(p.problems().get(0).startsWith("world #3"));
        assertTrue(p.problems().get(1).startsWith("world #4"));
        var notList = ProtectRules.parse(null, "world", null);
        assertTrue(notList.settings().worlds().isEmpty());
        assertEquals(1, notList.problems().size());
    }

    @Test
    void atMostFiftyWorldsAreUsed() {
        var names = new java.util.ArrayList<Object>();
        for (int i = 0; i < 52; i++) names.add("w" + i);
        var p = ProtectRules.parse(null, names, null);
        assertEquals(50, p.settings().worlds().size());
        assertEquals(2, p.problems().size());
    }

    @Test
    void actionsAreReadStrictlyAnEmptyListIsKeptAndANonListFallsBack() {
        var p = ProtectRules.parse(null, null, List.of("Break", "INTERACT", "explode", 3));
        assertEquals(Set.of(ProtectAction.BREAK, ProtectAction.INTERACT), p.settings().actions());
        assertEquals(2, p.problems().size());
        assertTrue(p.problems().get(0).contains("action #3"));
        var empty = ProtectRules.parse(null, null, List.of());
        assertTrue(empty.settings().actions().isEmpty());
        assertTrue(empty.problems().isEmpty());
        assertFalse(empty.settings().active());
        var notList = ProtectRules.parse(null, null, "break");
        assertEquals(ProtectSettings.DEFAULT_ACTIONS, notList.settings().actions());
        assertEquals(1, notList.problems().size());
    }

    @Test
    void theZoneIsASquareWithInclusiveEdgesAtEveryHeight() {
        assertTrue(ProtectRules.inside(100, -50, 100, -50, 16));
        assertTrue(ProtectRules.inside(100, -50, 116, -34, 16));
        assertTrue(ProtectRules.inside(100, -50, 84, -66, 16));
        assertFalse(ProtectRules.inside(100, -50, 117, -50, 16));
        assertFalse(ProtectRules.inside(100, -50, 100, -67, 16));
        assertFalse(ProtectRules.inside(100, -50, 83, -50, 16));
        assertFalse(ProtectRules.inside(0, 0, 0, 0, 0), "radius 0 protects nothing, not even the spawn block");
        assertFalse(ProtectRules.inside(Integer.MAX_VALUE, 0, Integer.MIN_VALUE, 0, 512), "no overflow");
    }

    @Test
    void blocksNeedsEveryConditionAndTheBypassWins() {
        var s = ProtectSettings.defaults();
        assertTrue(ProtectRules.blocks(s, ProtectAction.BREAK, "World", 0, 0, 5, 5, false));
        assertFalse(ProtectRules.blocks(s, ProtectAction.BREAK, "World", 0, 0, 5, 5, true), "bypass");
        assertFalse(ProtectRules.blocks(s, ProtectAction.INTERACT, "World", 0, 0, 5, 5, false), "not listed");
        assertFalse(ProtectRules.blocks(s, ProtectAction.BREAK, "World", 0, 0, 17, 0, false), "outside");
        var onlyNether = ProtectRules.parse(null, List.of("world_nether"), null).settings();
        assertFalse(ProtectRules.blocks(onlyNether, ProtectAction.BREAK, "world", 0, 0, 1, 1, false), "world not covered");
        assertTrue(ProtectRules.blocks(onlyNether, ProtectAction.BREAK, "WORLD_NETHER", 0, 0, 1, 1, false), "world match ignores case");
        assertFalse(ProtectRules.blocks(ProtectRules.parse(0, null, null).settings(), ProtectAction.BREAK, "w", 0, 0, 0, 0, false));
        assertFalse(ProtectRules.blocks(s, ProtectAction.BREAK, null, 0, 0, 0, 0, false), "no world");
    }

    @Test
    void noticeGapIsThreeSecondsInclusive() {
        assertTrue(ProtectRules.mayNotify(null, 0));
        assertFalse(ProtectRules.mayNotify(1000L, 3999L));
        assertTrue(ProtectRules.mayNotify(1000L, 4000L));
    }

    @Test
    void settingsRefuseAnOutOfRangeRadius() {
        assertThrows(IllegalArgumentException.class, () -> new ProtectSettings(-1, Set.of(), Set.of()));
        assertThrows(IllegalArgumentException.class, () -> new ProtectSettings(513, Set.of(), Set.of()));
    }
}
