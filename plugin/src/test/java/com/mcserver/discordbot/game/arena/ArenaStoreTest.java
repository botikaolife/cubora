package com.mcserver.discordbot.game.arena;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mcserver.discordbot.db.Database;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ArenaStoreTest {

    private static final UUID A = new UUID(0, 1);
    private static final UUID B = new UUID(0, 2);

    @Test
    void arenasAreStoredUnderOneName() throws Exception {
        try (Database db = Database.openInMemory()) {
            ArenaStore s = new ArenaStore(db);
            Arena a = s.create("Pit", GameKind.DUEL, 1);
            assertNotNull(a);
            assertNull(s.create("pit", GameKind.SUMO, 1), "names differ in more than case");
            new Blueprint(GameKind.DUEL, 0, 60, 0).setUp(a, "world");
            s.save(a.id, true, a.write());
            s.dirty(a.id, true);
            assertEquals(List.of(a.id), s.dirty());
            Arena back = s.load().get(0);
            assertTrue(back.open);
            assertEquals(a.write(), back.write());
            s.delete(a.id);
            assertTrue(s.load().isEmpty());
        }
    }

    @Test
    void matchesCountForEveryoneAndTheFastestTimeStays() throws Exception {
        try (Database db = Database.openInMemory()) {
            ArenaStore s = new ArenaStore(db);
            Map<UUID, String> names = Map.of(A, "Ann", B, "Bob");
            s.record(new ArenaStore.Played("Pit", GameKind.DUEL, 30, null, names, List.of(List.of(A), List.of(B)), Map.of()), 1);
            s.record(new ArenaStore.Played("Pit", GameKind.DUEL, 30, 5L, names, List.of(List.of(), List.of(A, B)), Map.of()), 2);
            assertEquals(new ArenaStore.Stat("", GameKind.DUEL, 2, 1, 0), s.stats(A).get(0));
            assertEquals(new ArenaStore.Stat("", GameKind.DUEL, 2, 0, 0), s.stats(B).get(0));
            assertEquals(1, s.top(GameKind.DUEL, 10).size());
            assertEquals("", db.queryOne("SELECT winners FROM mc_matches WHERE id = 2", r -> r.getString(1)));
            for (long ms : new long[] {9000, 0, 7000, 8000}) {
                s.record(new ArenaStore.Played("Run", GameKind.PARKOUR, 60, null, Map.of(A, "Ann"), ms == 0 ? List.of() : List.of(List.of(A)), ms == 0 ? Map.of() : Map.of(A, ms)), 3);
            }
            assertEquals(7000, s.top(GameKind.PARKOUR, 1).get(0).best());
        }
    }
}
