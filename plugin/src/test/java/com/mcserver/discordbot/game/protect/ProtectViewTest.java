package com.mcserver.discordbot.game.protect;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class ProtectViewTest {

    @Test
    void everyActionHasItsOwnRefusal() {
        assertEquals(3, java.util.Arrays.stream(ProtectAction.values()).map(ProtectView::refusal).distinct().count());
        assertTrue(ProtectView.refusal(ProtectAction.BREAK).contains("break"));
        assertTrue(ProtectView.refusal(ProtectAction.PLACE).contains("place"));
        assertTrue(ProtectView.refusal(ProtectAction.INTERACT).contains("use"));
    }

    @Test
    void statusSaysWhatWhereAndWhyOff() {
        assertEquals("Spawn protection: 16 blocks around the spawn of every world (stopped: break, place).",
                ProtectView.status(ProtectSettings.defaults()));
        assertEquals("Spawn protection: 5 blocks around the spawn of world w (stopped: interact).",
                ProtectView.status(new ProtectSettings(5, Set.of("w"), Set.of(ProtectAction.INTERACT))));
        assertTrue(ProtectView.status(new ProtectSettings(5, Set.of("b", "a"), Set.of(ProtectAction.BREAK))).contains("worlds a, b"));
        assertEquals("Spawn protection is off: the radius is 0.", ProtectView.status(new ProtectSettings(0, Set.of(), Set.of(ProtectAction.BREAK))));
        assertEquals("Spawn protection is off: no action is listed.", ProtectView.status(new ProtectSettings(4, Set.of(), Set.of())));
    }

    @Test
    void problemLinesAreCappedWithACountOfTheRest() {
        List<String> p = List.of("a", "b", "c", "d");
        assertEquals(List.of("gameplay.protection: a", "gameplay.protection: b", "gameplay.protection: ... and 2 more problems"),
                ProtectView.problemLines(p, 2));
        assertEquals(4, ProtectView.problemLines(p, 4).size());
        assertTrue(ProtectView.problemLines(List.of(), 5).isEmpty());
    }

    @Test
    void actionWordsAreMatchedIgnoringCaseAndSpaces() {
        assertEquals(java.util.Optional.of(ProtectAction.PLACE), ProtectAction.byLabel("  PlAcE "));
        assertTrue(ProtectAction.byLabel("explode").isEmpty());
        assertTrue(ProtectAction.byLabel(null).isEmpty());
    }
}
