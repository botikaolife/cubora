package com.mcserver.discordbot.game.custom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.custom.AutoStore.State;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class AutoStoreTest {

    @Test
    void aTurnIsTakenOnceAndCanBeGivenBack() {
        try (Database db = Database.openInMemory()) {
            AutoStore s = new AutoStore(db);
            assertEquals(0, s.claim("rule:a", "u", 60, false, 100));
            assertEquals(40, s.claim("rule:a", "u", 60, false, 120));
            assertEquals(0, s.claim("rule:a", "other", 60, false, 120));
            assertEquals(0, s.claim("rule:a", "u", 60, false, 160));
            assertEquals(-1, s.claim("rule:a", "u", 0, true, 9999), "a rule that became once-only counts earlier turns");
            assertEquals(1, s.release("rule:a", "u"));
            assertEquals(0, s.claim("rule:a", "u", 0, true, 9999));
            assertEquals(2, s.release("rule:a", null));
        }
    }

    @Test
    void turnsGoWithAMenuItemThatMoves() {
        try (Database db = Database.openInMemory()) {
            AutoStore s = new AutoStore(db);
            s.claim("menu:m/1", "u", 0, true, 1);
            s.move("menu:m/1", "menu:m/9");
            assertEquals(-1, s.claim("menu:m/9", "u", 0, true, 2));
            assertEquals(0, s.claim("menu:m/1", "u", 0, true, 2));
        }
    }

    @Test
    void stateHistoryAndRanksAreKept() {
        try (Database db = Database.openInMemory()) {
            AutoStore s = new AutoStore(db);
            s.save("a", new State("", "daily 18:00 UTC", 50, 0, 1));
            s.save("a", new State("paused by Ann", "daily 18:00 UTC", 0, 40, 2));
            assertEquals(new State("paused by Ann", "daily 18:00 UTC", 0, 40, 2), s.states().get("a"));
            s.log("rule:a", "join", "Bob", "DONE", "1 step", 10);
            s.log("rule:b", "join", "Bob", "FAILED", "x".repeat(500), 20);
            assertEquals(2, s.history(null, 10).size());
            assertEquals(300, s.history("rule:b", 10).get(0).detail().length());
            s.forget("rule:a");
            assertEquals(0, s.states().size());
            assertEquals(1, s.history("rule:a", 10).size(), "the history of a deleted rule stays");
            s.prune(15);
            assertEquals(1, s.history(null, 10).size());
            UUID u = UUID.randomUUID();
            assertNull(s.rank(u));
            s.rank(u, "vip");
            assertEquals("vip", s.rank(u));
        }
    }
}
