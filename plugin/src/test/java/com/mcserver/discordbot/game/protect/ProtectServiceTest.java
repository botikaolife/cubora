package com.mcserver.discordbot.game.protect;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProtectServiceTest {

    @Test
    void startsWithTheDefaults() {
        ProtectService s = new ProtectService();
        assertEquals(ProtectSettings.defaults(), s.settings());
        assertEquals(List.of(), s.problems());
    }

    @Test
    void configureKeepsTheReadSettingsAndProblems() {
        ProtectService s = new ProtectService();
        ProtectRules.Parsed p = s.configure(8, List.of("World"), List.of("break", "fly"));
        assertEquals(8, s.settings().radius());
        assertEquals(1, p.problems().size());
        assertEquals(p.problems(), s.problems());
        assertTrue(s.refuses(ProtectAction.BREAK, "WORLD", 0, 0, 8, -8, false));
        assertFalse(s.refuses(ProtectAction.BREAK, "WORLD", 0, 0, 9, 0, false), "one block outside");
        assertFalse(s.refuses(ProtectAction.PLACE, "world", 0, 0, 0, 0, false), "place is not listed");
        assertFalse(s.refuses(ProtectAction.BREAK, "nether", 0, 0, 0, 0, false), "world not covered");
    }

    @Test
    void bypassAndMissingKeysAndReload() {
        ProtectService s = new ProtectService();
        s.configure(null, null, null);
        assertTrue(s.refuses(ProtectAction.PLACE, "any", 100, 100, 110, 90, false));
        assertFalse(s.refuses(ProtectAction.PLACE, "any", 100, 100, 110, 90, true));
        s.configure(0, null, null);
        assertFalse(s.refuses(ProtectAction.PLACE, "any", 0, 0, 0, 0, false), "radius 0 is off");
    }

    @Test
    void noticeIsThrottledPerPlayerAndForgottenOnQuit() {
        ProtectService s = new ProtectService();
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        assertTrue(s.shouldNotify(a, 1_000));
        assertFalse(s.shouldNotify(a, 1_000 + ProtectRules.NOTICE_GAP_MILLIS - 1));
        assertTrue(s.shouldNotify(b, 1_001), "another player is independent");
        assertTrue(s.shouldNotify(a, 1_000 + ProtectRules.NOTICE_GAP_MILLIS));
        s.forget(a);
        assertTrue(s.shouldNotify(a, 1_000 + ProtectRules.NOTICE_GAP_MILLIS + 1));
        s.clear();
        assertTrue(s.shouldNotify(b, 1_002));
    }
}
