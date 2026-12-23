package com.mcserver.discordbot.game.mode;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.mode.LifeStore.Mode;
import com.mcserver.discordbot.game.mode.LifeStore.Status;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class LifeStoreTest {

    private static final LifeStore.Rules HEARTS = new LifeStore.Rules(3, 5, 0, 0);

    private final Database db = Database.openInMemory();
    private final LifeStore store = new LifeStore(db);
    private final UUID a = UUID.randomUUID();
    private final UUID b = UUID.randomUUID();

    @AfterEach
    void close() {
        db.close();
    }

    private LifeStore.Entry hearts(UUID who, String name) {
        return store.load(Mode.HEARTS, "1", who, name, HEARTS, 0);
    }

    @Test
    void aKillMovesAHeartAndTheSamePairMustWait() {
        LifeStore.Kill k = store.kill("1", a, "A", b, "B", 1, 600, HEARTS, 1000);
        assertEquals(4, k.killer().amount());
        assertEquals(2, k.victim().amount());
        assertEquals(LifeStore.KillStatus.REPEATED, store.kill("1", a, "A", b, "B", 1, 600, HEARTS, 1599).status());
        assertEquals(LifeStore.KillStatus.STOLEN, store.kill("1", a, "A", b, "B", 1, 600, HEARTS, 1600).status());
        LifeStore.Kill last = store.kill("1", a, "A", b, "B", 1, 0, HEARTS, 1601);
        assertTrue(last.victim().out());
        assertEquals(1, last.lost());
        assertEquals(0, last.gained(), "the killer is full");
        assertEquals(5, last.killer().amount());
        assertEquals(1, store.eliminated(Mode.HEARTS, "1", 10).size());
    }

    @Test
    void aStealNeverTakesMoreThanThereIsAndTheFloorHolds() {
        assertEquals(3, store.kill("1", a, "A", b, "B", 10, 0, HEARTS, 1).lost());
        LifeStore.Rules floor = new LifeStore.Rules(3, 5, 1, 0);
        UUID c = UUID.randomUUID();
        LifeStore.Entry e = store.lose(Mode.HEARTS, "1", c, "C", 9, "", "DEATH", floor, 1);
        assertEquals(1, e.amount());
        assertFalse(e.out());
    }

    @Test
    void reviveCostsTheReviverAndNeverTheirLastHeart() {
        hearts(a, "A");
        store.set(Mode.HEARTS, "1", b, "B", 0, "staff", HEARTS, 1);
        assertEquals(Status.NOT_ENOUGH, store.transfer(Mode.HEARTS, "1", a, "A", b, 3, 2, true, "REVIVE", HEARTS, 2).status());
        LifeStore.Result r = store.transfer(Mode.HEARTS, "1", a, "A", b, 2, 2, true, "REVIVE", HEARTS, 2);
        assertTrue(r.ok());
        assertEquals(1, r.actor().amount());
        assertEquals(2, r.target().amount());
        assertFalse(r.target().out());
        assertEquals(Status.NOT_OUT, store.transfer(Mode.HEARTS, "1", a, "A", b, 0, 2, true, "REVIVE", HEARTS, 3).status());
        assertEquals(Status.UNKNOWN, store.transfer(Mode.HEARTS, "1", a, "A", a, 0, 1, false, "GIVE", HEARTS, 3).status());
    }

    @Test
    void aWithdrawnHeartWorksOnceAndOnlyInItsSeason() {
        assertEquals(2, store.withdraw("1", a, "A", "item", HEARTS, 1).actor().amount());
        assertEquals(Status.OTHER_SEASON, store.use("2", "item", b, "B", HEARTS, 2).status());
        assertEquals(4, store.use("1", "item", b, "B", HEARTS, 2).actor().amount());
        assertEquals(Status.UNKNOWN, store.use("1", "item", a, "A", HEARTS, 3).status(), "a copy is worthless");
        assertEquals(Status.UNKNOWN, store.use("1", "forged", a, "A", HEARTS, 3).status());
        store.withdraw("1", a, "A", "second", HEARTS, 4);
        assertEquals(Status.NOT_ENOUGH, store.withdraw("1", a, "A", "third", HEARTS, 5).status(), "the last heart stays");
    }

    @Test
    void livesComeBackWithTimeAndEndAnElimination() {
        LifeStore.Rules lives = new LifeStore.Rules(3, 3, 0, 100);
        store.load(Mode.LIVES, "1", a, "A", lives, 0);
        for (int i = 0; i < 3; i++) store.lose(Mode.LIVES, "1", a, "A", 1, "", "DEATH", lives, 1000 + i);
        assertTrue(store.peek(Mode.LIVES, "1", a, lives, 1050).out());
        LifeStore.Entry later = store.peek(Mode.LIVES, "1", a, lives, 1100);
        assertEquals(1, later.amount());
        assertFalse(later.out());
        assertEquals(3, store.peek(Mode.LIVES, "1", a, lives, 99_999).amount(), "never above the most");
    }

    @Test
    void aNewSeasonStartsFreshAndKeepsTheOldOne() {
        store.set(Mode.HEARTS, "1", a, "A", 0, "staff", HEARTS, 1);
        assertEquals(3, store.load(Mode.HEARTS, "2", a, "A", HEARTS, 2).amount());
        assertTrue(store.peek(Mode.HEARTS, "1", a, HEARTS, 2).out());
        assertEquals(3, store.load(Mode.LIVES, "1", a, "A", HEARTS, 2).amount(), "hearts and lives are separate");
    }
}
