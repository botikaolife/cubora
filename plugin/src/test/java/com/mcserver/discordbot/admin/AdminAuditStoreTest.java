package com.mcserver.discordbot.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.mcserver.discordbot.db.Database;
import java.util.List;
import org.junit.jupiter.api.Test;

class AdminAuditStoreTest {

    @Test
    void recordsAndReturnsNewestFirst() {
        try (Database db = Database.openInMemory()) {
            AdminAuditStore store = new AdminAuditStore(db);
            store.record("g1", "111111111111111111", "alice", "Steve", Tier.ADMIN, "server.save", "");
            store.record("g1", "111111111111111111", "alice", null, Tier.ADMIN, "whitelist.add", "Alex");

            List<AdminAuditStore.Entry> entries = store.recent(10);
            assertEquals(2, entries.size());
            assertEquals("whitelist.add", entries.get(0).action());
            assertEquals("Alex", entries.get(0).detail());
            assertEquals("", entries.get(0).actorMinecraftName());
            assertEquals("Steve", entries.get(1).actorMinecraftName());
            assertEquals("ADMIN", entries.get(1).tier());
            assertEquals(1, store.recent(1).size());
        }
    }
}
