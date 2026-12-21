package com.mcserver.discordbot.pvp;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mcserver.discordbot.db.Database;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PvpStoreTest {

    @Test
    void defaultsToEnabled() {
        try (Database db = Database.openInMemory()) {
            assertTrue(new PvpStore(db).isEnabled(UUID.randomUUID()));
        }
    }

    @Test
    void choiceSurvivesARestart() {
        try (Database db = Database.openInMemory()) {
            UUID uuid = UUID.randomUUID();
            new PvpStore(db).save(uuid, false);

            PvpStore fresh = new PvpStore(db);
            assertTrue(fresh.isEnabled(uuid), "nothing is loaded until load() runs");
            fresh.load(uuid);
            assertFalse(fresh.isEnabled(uuid));
        }
    }

    @Test
    void savingAgainOverwritesTheOldChoice() {
        try (Database db = Database.openInMemory()) {
            UUID uuid = UUID.randomUUID();
            PvpStore store = new PvpStore(db);
            store.save(uuid, false);
            store.save(uuid, true);

            PvpStore fresh = new PvpStore(db);
            fresh.load(uuid);
            assertTrue(fresh.isEnabled(uuid));
        }
    }

    @Test
    void setEnabledAppliesImmediatelyAndUnloadForgets() {
        try (Database db = Database.openInMemory()) {
            UUID uuid = UUID.randomUUID();
            PvpStore store = new PvpStore(db);
            store.setEnabled(uuid, false);
            assertFalse(store.isEnabled(uuid));
            store.unload(uuid);
            assertTrue(store.isEnabled(uuid));
        }
    }
}
