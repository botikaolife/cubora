package com.mcserver.discordbot.game.mine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.economy.EconomyStore;
import com.mcserver.discordbot.game.util.Money;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class MineTest {

    private static Map<String, Integer> fill(String raw) {
        return MineRules.fill(raw, n -> List.of("STONE", "COAL_ORE").contains(n));
    }

    @Test
    void aFillingIsReadAndPickedByWeight() {
        Map<String, Integer> f = fill("stone 80, COAL_ORE 20%");
        assertEquals("STONE 80, COAL_ORE 20", MineRules.fillText(f));
        assertEquals("STONE", MineRules.pick(f, 0));
        assertEquals("STONE", MineRules.pick(f, 0.799));
        assertEquals("COAL_ORE", MineRules.pick(f, 0.8));
        assertEquals("COAL_ORE", MineRules.pick(f, 0.9999999));
        assertEquals(Map.of("STONE", 1), fill("STONE"));
        for (String bad : List.of("", "DIRT 5", "STONE 0", "STONE -1", "STONE x", "STONE 5, STONE 5", "STONE 5 5")) assertNull(fill(bad), bad);
    }

    @Test
    void theLadderSkipsBadLinesAndStartsFree() {
        List<String> problems = new ArrayList<>();
        List<MineRules.Rank> ladder = MineRules.ladder(List.of("A 50", "B 1000", "b 2000", "C", "D -5", "E 0"), problems);
        assertEquals(List.of("A", "B", "E"), ladder.stream().map(MineRules.Rank::name).toList());
        assertEquals(0, ladder.get(0).cents());
        assertEquals(100_000, ladder.get(1).cents());
        assertEquals(List.of("b 2000", "C", "D -5"), problems);
        assertEquals(1, MineRules.tier(ladder, "b"));
        assertEquals(-1, MineRules.tier(ladder, "Z"));
    }

    @Test
    void prestigeRaisesPricesWithoutOverflow() {
        assertEquals(1000, MineRules.price(1000, 0, 50));
        assertEquals(2000, MineRules.price(1000, 2, 50));
        assertEquals(Money.MAX_CENTS, MineRules.price(Money.MAX_CENTS, 1000, 1000));
        assertTrue(MineRules.emptied(60, 100, 60));
        assertFalse(MineRules.emptied(59, 100, 60));
        assertFalse(MineRules.emptied(100, 100, 0), "timer only");
    }

    @Test
    void aRankUpIsPaidExactlyOnce() {
        try (Database db = Database.openInMemory()) {
            EconomyStore economy = new EconomyStore(db);
            MineStore store = new MineStore(db, economy);
            UUID a = UUID.randomUUID();
            economy.ensureAccount(a, 1500);
            MineStore.Standing zero = new MineStore.Standing(0, 0);
            MineStore.Standing one = new MineStore.Standing(1, 0);
            assertEquals(zero, store.standing(a));
            assertEquals(MineStore.Status.OK, store.advance(a, "A", zero, one, 1000, "Rank B", 1));
            assertEquals(MineStore.Status.CHANGED, store.advance(a, "A", zero, one, 100, "Rank B", 2));
            assertEquals(MineStore.Status.NO_MONEY, store.advance(a, "A", one, new MineStore.Standing(2, 0), 1000, "Rank C", 3));
            assertEquals(one, store.standing(a));
            assertEquals(500, economy.find(a));
        }
    }

    @Test
    void minesSurviveARestart() {
        try (Database db = Database.openInMemory()) {
            MineStore store = new MineStore(db, new EconomyStore(db));
            MineStore.Mine m = new MineStore.Mine("a", "world", -5, 10, -5, 4, 19, 4, "STONE 1", "", 15, "0;20;0;0;0;world");
            store.save(m);
            store.save(m.with("COAL_ORE 1", "B", 0, m.spawn()));
            assertEquals(List.of(m.with("COAL_ORE 1", "B", 0, m.spawn())), store.all());
            assertEquals(1000, m.volume());
            assertTrue(m.contains("world", -5, 19, 4));
            assertFalse(m.contains("world", 5, 19, 4));
            store.delete("a");
            assertEquals(List.of(), store.all());
        }
    }
}
