package com.mcserver.discordbot.automod;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.util.SettingsStore;
import org.junit.jupiter.api.Test;

class AutoModStoreTest {

    @Test
    void changesAreSavedAndPickedUpDespiteTheCache() {
        try (Database db = Database.openInMemory()) {
            AutoModStore store = new AutoModStore(new SettingsStore(db));
            assertFalse(store.get("g1").enabled());

            store.put("g1", AutoModConfig.K_ENABLED, "true");
            store.put("g1", AutoModConfig.K_WORDS, "foo,bar");
            AutoModConfig cfg = store.get("g1");
            assertTrue(cfg.enabled());
            assertEquals(2, cfg.bannedWords().size());

            assertFalse(store.get("g2").enabled(), "another server is unaffected");

            store.remove("g1", AutoModConfig.K_WORDS);
            assertTrue(store.get("g1").bannedWords().isEmpty());
        }
    }
}
