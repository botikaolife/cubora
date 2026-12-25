package com.mcserver.discordbot.game.worlds;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.SavedLocation;
import com.mcserver.discordbot.settings.ModuleCatalog;
import com.mcserver.discordbot.settings.ModuleRegistry;
import com.mcserver.discordbot.settings.ModuleSide;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class WorldBookTest {

    private static final ModuleRegistry MODULES = ModuleCatalog.defaults();
    private static final WorldBook.Entry MAIN = new WorldBook.Entry("survival", "Survival", WorldKind.SURVIVAL, "world", false);
    private static final WorldBook.Entry SKY = new WorldBook.Entry("skyblock", "Sky", WorldKind.SKYBLOCK, "cubora_islands", false);
    private static final WorldBook.Entry FLAT = new WorldBook.Entry("creative", "Creative", WorldKind.CREATIVE, "cubora_creative", false);

    private static WorldBook book() {
        WorldBook b = new WorldBook(MODULES::requirements);
        b.put(MAIN);
        b.put(SKY);
        b.put(FLAT);
        return b;
    }

    @Test
    void everythingAWorldNamesExists() {
        for (String f : WorldBook.FEATURES) {
            assertNotNull(MODULES.module(f), f);
            assertEquals(ModuleSide.MINECRAFT, MODULES.module(f).side(), f);
        }
        for (WorldKind k : WorldKind.values()) {
            if (k.needs != null) assertNotNull(MODULES.module(k.needs), k.id());
            assertTrue(WorldBook.FEATURES.containsAll(k.without), k.id());
            k.rules.forEach((rule, value) -> assertEquals(value, WorldRule.find(rule).read(value), k.id() + " " + rule));
        }
        assertTrue(WorldBook.FEATURES.containsAll(WorldKind.MODES));
        assertTrue(WorldBook.FEATURES.containsAll(WorldKind.NOT_WITH_FREE_ITEMS));
    }

    @Test
    void knowsWhichWorldBelongsWhere() {
        WorldBook b = book();
        assertEquals("survival", b.idOf("world_nether"));
        assertEquals("skyblock", b.idOf("cubora_islands"));
        assertEquals("survival", b.idOf("made_by_another_plugin"));
        assertEquals("lobby", b.idOf("cubora_hub"));
        b.put(SKY.removed(true));
        assertEquals("survival", b.idOf("cubora_islands"));
    }

    @Test
    void whatNeedsASwitchedOffFeatureIsOffToo() {
        WorldBook b = book();
        b.set("skyblock", "economy", false);
        assertTrue(b.off("cubora_islands", "economy"));
        assertTrue(b.off("cubora_islands", "shop"));
        assertFalse(b.off("cubora_islands", "homes"));
        assertFalse(b.off("cubora_islands", "stats"), "profiles are for the whole server");
        assertFalse(b.off("world", "shop"));
        assertTrue(b.off("cubora_creative", "shop"), "free items must not become money");
        assertFalse(b.offEverywhere("economy"));
        b.set("survival", "economy", false);
        b.set("creative", "economy", false);
        assertTrue(b.offEverywhere("economy"));
        assertEquals(List.of("economy", "shop"), b.withNeeds("shop"));
    }

    @Test
    void aWorldMadeAnewHasItsOwnItems() {
        WorldBook b = book();
        assertEquals("survival", b.itemsOf(MAIN));
        b.rule("survival", WorldBook.ROUND, "2");
        assertEquals("survival#2", b.itemsOf(MAIN));
        b.rule("survival", WorldBook.ROUND, "x");
        assertEquals("survival", b.itemsOf(MAIN));
        assertEquals("lobby", b.itemsOf(null));
        assertFalse(MAIN.made());
        assertTrue(SKY.made());
        assertTrue(new WorldBook.Entry("survival", "Survival", WorldKind.SURVIVAL, "cubora_survival_2", false).made());
        assertEquals("2", WorldsModule.nextSeason("1"));
        assertEquals("summer-2", WorldsModule.nextSeason("summer"));
        assertEquals("summer-3", WorldsModule.nextSeason("summer-2"));
    }

    @Test
    void rulesOnlyShowWhereTheyMatter() {
        assertTrue(WorldRule.ISLANDS.fits(WorldKind.SKYBLOCK));
        assertFalse(WorldRule.ISLANDS.fits(WorldKind.SURVIVAL));
        assertTrue(WorldRule.SPAWN_PROTECTION.fits(WorldKind.SURVIVAL));
        assertFalse(WorldRule.SPAWN_PROTECTION.fits(WorldKind.PLOTS));
    }

    @Test
    void idsAreSafeAsFolderNames() {
        assertTrue(WorldBook.validId("sky-2"));
        for (String bad : List.of("", "..", "a/b", "Lobby".toLowerCase(), "a_nether", "x".repeat(25), "a b", "_a")) assertFalse(WorldBook.validId(bad), bad);
    }

    @Test
    void worldsSwitchesAndRulesAreRemembered() {
        try (Database db = Database.openInMemory()) {
            WorldStore store = new WorldStore(db);
            store.save(MAIN, 0);
            store.save(SKY, 5);
            store.save(SKY.named("Islands"), 9);
            store.feature("skyblock", "economy", false);
            store.feature("skyblock", "homes", false);
            store.feature("skyblock", "homes", true);
            store.rule("skyblock", "pvp", "off");
            WorldBook b = new WorldBook(MODULES::requirements);
            store.load(b);
            assertEquals("Islands", b.get("skyblock").name());
            assertTrue(b.off("cubora_islands", "shop"));
            assertFalse(b.off("cubora_islands", "homes"));
            assertEquals("off", b.rule("skyblock", "pvp"));
            assertNull(b.rule("survival", "pvp"));
        }
    }

    @Test
    void everyWorldKeepsItsOwnItems() {
        try (Database db = Database.openInMemory()) {
            WorldStore store = new WorldStore(db);
            UUID p = UUID.randomUUID();
            SavedLocation at = new SavedLocation("world", 1, 2, 3, 0, 0);
            assertNull(store.swap(p, "survival", new WorldStore.Kept("s1", "e1", at, null), "skyblock", 1));
            WorldStore.Kept back = store.swap(p, "skyblock", new WorldStore.Kept("s2", "e2", null, null), "survival", 2);
            assertEquals("s1", back.data());
            assertEquals("e1", back.ender());
            assertEquals(at, back.place());
            assertNull(back.bed());
            assertEquals("s3", store.swap(p, "survival", new WorldStore.Kept("s3", "e3", null, null), "survival", 3).data());
            assertEquals(at, store.kept(p, "survival").place(), "an unknown place does not replace a known one");
        }
    }

    @Test
    void moneyHasNoPlaceInTheLobby() {
        WorldBook b = new WorldBook(m -> List.of());
        b.put(new WorldBook.Entry("survival", "Survival", WorldKind.SURVIVAL, "world", false));
        for (String module : List.of("economy", "bank", "auction", "bounties", "shop")) {
            assertTrue(b.off("cubora_hub", module), module);
            assertFalse(b.off("world", module), module);
        }
    }
}
