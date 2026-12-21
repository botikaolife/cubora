package com.mcserver.discordbot.db;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.mcserver.discordbot.settings.SetupStateStore;
import java.io.File;
import java.nio.file.Files;
import java.sql.Connection;
import java.sql.Statement;
import java.util.Map;
import java.util.Properties;
import org.junit.jupiter.api.Test;

class MigrationV7Test {

    @Test
    void upgradesAV6DatabaseAndTheStoreRoundTrips() throws Exception {
        File dir = Files.createTempDirectory("minecord-v7").toFile();
        File file = new File(dir, "minecord.db");
        try (Connection c = new org.sqlite.JDBC().connect("jdbc:sqlite:" + file.getAbsolutePath(), new Properties());
             Statement st = c.createStatement()) {
            for (int i = 0; i < 6; i++) for (String sql : Migrations.STEPS.get(i)) st.execute(sql);
            st.execute("INSERT INTO module_settings(key,value,updated_at,updated_by) VALUES ('homes.enabled','false',1,'x')");
            st.execute("PRAGMA user_version = 6");
        }
        try (Database db = Database.open(file)) {
            assertEquals(Migrations.latestVersion(), db.schemaVersion());
            assertEquals("false", db.queryOne("SELECT value FROM module_settings", r -> r.getString(1)));
            SetupStateStore store = new SetupStateStore(db);
            assertEquals(Map.of(), store.loadAll());
            store.put("minecraft.completed", "true", "Alex", 100L);
            store.put("minecraft.completed", "true", "Sam", 200L);
            store.put("minecraft.preset", "full", "Sam", 200L);
            Map<String, SetupStateStore.Entry> all = store.loadAll();
            assertEquals(2, all.size());
            assertEquals(new SetupStateStore.Entry("true", 200L, "Sam"), all.get("minecraft.completed"));
            store.delete("minecraft.completed");
            assertNull(store.loadAll().get("minecraft.completed"));
        }
        try (Database db = Database.open(file)) {
            assertEquals(Migrations.latestVersion(), db.schemaVersion());
            assertEquals("full", new SetupStateStore(db).loadAll().get("minecraft.preset").value());
        }
    }
}
