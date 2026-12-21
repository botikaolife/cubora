package com.mcserver.discordbot.game.plot;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.economy.EconomyStore;
import com.mcserver.discordbot.game.island.IslandRules;
import com.mcserver.discordbot.game.island.IslandStore;
import com.mcserver.discordbot.game.mode.Grid;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class PlotAndIslandTest {

    private final Database db = Database.openInMemory();
    private final EconomyStore economy = new EconomyStore(db);
    private final UUID a = UUID.randomUUID();
    private final UUID b = UUID.randomUUID();

    @AfterEach
    void close() {
        db.close();
    }

    @Test
    void aPlotHasOneOwnerAndRemovingItForgetsTheTrust() {
        PlotStore plots = new PlotStore(db);
        Grid.Cell cell = new Grid.Cell(-2, 3);
        assertTrue(plots.add(new PlotStore.Plot(cell, a, "A", 1, Map.of())));
        assertFalse(plots.add(new PlotStore.Plot(cell, b, "B", 2, Map.of())), "already taken");
        plots.trust(cell, b, "B");
        assertEquals(Map.of(b, "B"), plots.all().get(0).trusted());
        plots.untrust(cell, b);
        assertEquals(Map.of(), plots.all().get(0).trusted());
        plots.trust(cell, b, "B");
        plots.remove(cell);
        assertTrue(plots.add(new PlotStore.Plot(cell, b, "B", 3, Map.of())));
        assertEquals(Map.of(), plots.all().get(0).trusted(), "a new owner does not inherit old trust");
    }

    @Test
    void islandNumbersAreNeverReusedAndStartingOverMustWait() {
        IslandStore islands = new IslandStore(db, economy);
        long first = islands.create(a, "A", 100, 3600, 1000);
        assertTrue(first > 0);
        assertEquals(-1, islands.create(a, "A", 100, 3600, 1001));
        assertTrue(islands.join(first, b, "B", 2, 1001));
        assertEquals(-1, islands.create(b, "B", 100, 3600, 1002));
        assertFalse(islands.join(first, UUID.randomUUID(), "C", 2, 1002), "full");
        islands.delete(first, 2000);
        assertEquals(List.of(), islands.all());
        assertEquals(-2, islands.create(a, "A", 100, 3600, 2001));
        assertTrue(islands.create(b, "B", 100, 3600, 2001) > first, "a former member is free at once");
        assertTrue(islands.create(a, "A", 100, 3600, 5600) > first);
    }

    @Test
    void anUpgradeIsPaidOnceOrNotAtAll() {
        IslandStore islands = new IslandStore(db, economy);
        long id = islands.create(a, "A", 100, 0, 1);
        economy.ensureAccount(a, 1500);
        assertEquals(IslandStore.Upgrade.OK, islands.upgrade(id, 0, 120, a, 1000));
        assertEquals(IslandStore.Upgrade.CHANGED, islands.upgrade(id, 0, 120, a, 100), "a second click with the old state");
        assertEquals(IslandStore.Upgrade.NO_MONEY, islands.upgrade(id, 1, 140, a, 2000));
        assertEquals(500, economy.find(a));
        assertEquals(120, islands.all().get(0).size());
    }

    @Test
    void theShippedChallengesAndValuesCanBeRead() throws Exception {
        try (var in = PlotAndIslandTest.class.getResourceAsStream("/config.yml")) {
            Map<String, Object> root = new org.yaml.snakeyaml.Yaml().load(in);
            Map<?, ?> islands = (Map<?, ?>) ((Map<?, ?>) root.get("gameplay")).get("islands");
            @SuppressWarnings("unchecked") List<String> challenges = (List<String>) islands.get("challenges");
            @SuppressWarnings("unchecked") List<String> values = (List<String>) islands.get("values");
            IslandRules.Config c = IslandRules.parse(challenges, values, n -> org.bukkit.Material.getMaterial(n) != null);
            assertEquals(List.of(), c.problems());
            assertEquals(challenges.size(), c.challenges().size());
        }
    }

    @Test
    void badLinesAreSkippedAndSizesStayInRange() {
        IslandRules.Config c = IslandRules.parse(List.of("a STONE 5 MONEY 1", "a STONE 5 MONEY 1", "b NOPE 5 MONEY 1", "c STONE 0 MONEY 1", "d STONE", ""),
                List.of("STONE 5", "STONE x", "NOPE 1"), n -> n.equals("STONE"));
        assertEquals(1, c.challenges().size());
        assertEquals(7, c.problems().size());
        assertEquals(120, IslandRules.nextSize(100, 20, 200));
        assertEquals(200, IslandRules.nextSize(190, 20, 200));
        assertEquals(200, IslandRules.nextSize(200, 20, 150), "never smaller");
        assertEquals(300_000, IslandRules.upgradeCents(1000, 2));
    }
}
