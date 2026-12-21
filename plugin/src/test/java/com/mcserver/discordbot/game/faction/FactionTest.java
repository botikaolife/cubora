package com.mcserver.discordbot.game.faction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.economy.EconomyStore;
import com.mcserver.discordbot.game.faction.FactionBook.Chunk;
import com.mcserver.discordbot.game.faction.FactionBook.Claim;
import com.mcserver.discordbot.game.faction.FactionBook.Faction;
import com.mcserver.discordbot.game.faction.FactionBook.Member;
import com.mcserver.discordbot.game.faction.FactionBook.Power;
import com.mcserver.discordbot.game.faction.FactionBook.Relation;
import com.mcserver.discordbot.game.faction.FactionBook.Role;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class FactionTest {

    private final UUID a = UUID.randomUUID();
    private final UUID b = UUID.randomUUID();
    private final FactionBook book = new FactionBook();
    private final Faction red = book.add(1, "Red", "");
    private final Faction blue = book.add(2, "Blue", "");

    {
        book.put(red, new Member(a, "A", Role.LEADER));
        book.put(blue, new Member(b, "B", Role.LEADER));
    }

    private Claim claim(Faction f, int x, boolean raids) {
        return book.claim(f, new Chunk("world", x, 0), raids, 1000, 2, 10);
    }

    @Test
    void landIsLimitedByPowerAndPowerReturns() {
        assertEquals(Claim.OK, claim(red, 0, false));
        book.own(new Chunk("world", 0, 0), 1);
        assertEquals(Claim.ALREADY_YOURS, claim(red, 0, false));
        book.own(new Chunk("world", 1, 0), 1);
        assertEquals(Claim.NO_POWER, claim(red, 2, false));
        book.power(a, new Power(0, 1000));
        assertEquals(0, book.power(a, 1599, 2, 10));
        assertEquals(1, book.power(a, 1600, 2, 10));
        assertEquals(2, book.power(a, 999_999, 2, 10));
    }

    @Test
    void landIsOnlyTakenInARaidFromAWeakEnemy() {
        book.own(new Chunk("world", 0, 0), 1);
        book.power(a, new Power(0, 1000));
        assertEquals(Claim.TAKEN, claim(blue, 0, true), "not an enemy");
        book.link(1, 2, false);
        assertEquals(Claim.TAKEN, claim(blue, 0, false), "raids are off");
        assertEquals(Claim.OVERCLAIM, claim(blue, 0, true));
        book.power(a, new Power(1, 1000));
        assertEquals(Claim.TAKEN, claim(blue, 0, true), "enough power protects it");
    }

    @Test
    void alliancesNeedBothSidesAndOneSideMakesEnemies() {
        book.link(1, 2, true);
        assertEquals(Relation.NEUTRAL, book.relation(red, blue));
        book.link(2, 1, true);
        assertEquals(Relation.ALLY, book.relation(red, blue));
        book.link(2, 1, false);
        assertEquals(Relation.ENEMY, book.relation(red, blue));
        assertEquals(Relation.SAME, book.relation(red, red));
        assertEquals(Relation.NEUTRAL, book.relation(red, null));
    }

    @Test
    void everythingSurvivesARestartAndDisbandingFreesTheLand() {
        try (Database db = Database.openInMemory()) {
            EconomyStore economy = new EconomyStore(db);
            FactionStore store = new FactionStore(db, economy);
            economy.ensureAccount(a, 1000);
            assertEquals(-1, store.create("Red", a, "A", 2000, 50));
            long id = store.create("Red", a, "A", 600, 50);
            assertTrue(id > 0);
            assertEquals(400, economy.find(a));
            assertEquals(0, store.create("RED", b, "B", 0, 51), "names ignore case");
            assertEquals(0, store.create("Other", a, "A", 100, 51), "one faction per player");
            assertEquals(400, economy.find(a), "a refusal costs nothing");
            long other = store.create("Blue", b, "B", 0, 52);
            Chunk c = new Chunk("world", -3, 4);
            store.own(c, id);
            store.power(a, new Power(3, 60));
            store.link(id, other, true);
            store.link(other, id, true);
            store.home(id, "home");
            FactionBook loaded = store.load();
            assertSame(loaded.of(a), loaded.at(c));
            assertEquals("home", loaded.of(a).home);
            assertEquals(Relation.ALLY, loaded.relation(loaded.of(a), loaded.of(b)));
            assertEquals(3, loaded.power(a, 60, 10, 60));
            store.disband(other);
            store.disband(id);
            FactionBook empty = store.load();
            assertNull(empty.at(c));
            assertNull(empty.of(a));
            assertNotEquals(id, store.create("Red", a, "A", 0, 500), "an old invitation cannot fit a new faction");
        }
    }

    @Test
    void theInMemoryBookForgetsADisbandedFaction() {
        book.own(new Chunk("world", 0, 0), 1);
        book.link(2, 1, false);
        book.disband(red);
        assertNull(book.at(new Chunk("world", 0, 0)));
        assertNull(book.of(a));
        assertEquals(1, book.ranked().size());
        assertTrue(book.names(blue, Relation.ENEMY).isEmpty());
    }
}
