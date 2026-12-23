package com.mcserver.discordbot.setup;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.util.SettingsStore;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class CustomThemeStoreTest {

    private static Database db() {
        return Database.openInMemory();
    }

    @Test
    void saveLoadRoundTripKeepsEverything() {
        try (Database db = db()) {
            CustomThemeStore store = new CustomThemeStore(new SettingsStore(db));
            CustomTheme theme = new CustomTheme("survival", Set.of("pvp-arena", "tickets"), Map.of("general", "Town Square", "admin", "Owner = Boss"));
            store.save("g1", theme);
            assertEquals(theme, store.load("g1"));
            assertTrue(store.has("g1"));
        }
    }

    @Test
    void eachServerHasItsOwnLayout() {
        try (Database db = db()) {
            CustomThemeStore store = new CustomThemeStore(new SettingsStore(db));
            store.save("g1", new CustomTheme("survival", Set.of(), Map.of()));
            store.save("g2", new CustomTheme("pvp", Set.of(), Map.of()));
            assertEquals("survival", store.load("g1").baseId());
            assertEquals("pvp", store.load("g2").baseId());
            assertFalse(store.has("g3"));
            assertNull(store.load("g3"));
        }
    }

    @Test
    void saveReplacesAndClearForgets() {
        try (Database db = db()) {
            CustomThemeStore store = new CustomThemeStore(new SettingsStore(db));
            store.save("g1", new CustomTheme("survival", Set.of("a"), Map.of()));
            store.save("g1", new CustomTheme("pvp", Set.of(), Map.of("b", "Bee")));
            assertEquals(new CustomTheme("pvp", Set.of(), Map.of("b", "Bee")), store.load("g1"));
            store.clear("g1");
            assertFalse(store.has("g1"));
            assertNull(store.raw("g1"));
        }
    }

    @Test
    void damagedTextLoadsAsNothingButStaysForTheResolverToReport() {
        try (Database db = db()) {
            SettingsStore settings = new SettingsStore(db);
            CustomThemeStore store = new CustomThemeStore(settings);
            settings.set("g1", CustomThemeStore.KEY, "base=survival\nwhat");
            assertNull(store.load("g1"));
            assertEquals("base=survival\nwhat", store.raw("g1"));
            ThemeResolver r = ThemeResolver.resolve("custom", java.util.List.of(), store.raw("g1"));
            assertTrue(r.problem().contains("damaged"), r.problem());
        }
    }

    @Test
    void blankValueCountsAsNoLayout() {
        try (Database db = db()) {
            SettingsStore settings = new SettingsStore(db);
            settings.set("g1", CustomThemeStore.KEY, "  ");
            assertNull(new CustomThemeStore(settings).raw("g1"));
        }
    }
}
