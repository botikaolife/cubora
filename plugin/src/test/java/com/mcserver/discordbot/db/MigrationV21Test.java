package com.mcserver.discordbot.db;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.mcserver.discordbot.game.hub.HubStore;
import java.io.File;
import java.nio.file.Files;
import java.sql.Connection;
import java.sql.Statement;
import java.util.Properties;
import org.junit.jupiter.api.Test;

class MigrationV21Test {

    @Test
    void upgradesAV20DatabaseAndKeepsItsData() throws Exception {
        File file = new File(Files.createTempDirectory("minecord-v21").toFile(), "minecord.db");
        try (Connection c = new org.sqlite.JDBC().connect("jdbc:sqlite:" + file.getAbsolutePath(), new Properties());
             Statement st = c.createStatement()) {
            for (int i = 0; i < 20; i++) for (String sql : Migrations.STEPS.get(i)) st.execute(sql);
            st.execute("INSERT INTO balances(uuid, balance, updated_at) VALUES ('a', 500, 1)");
            st.execute("PRAGMA user_version = 20");
        }
        try (Database db = Database.open(file)) {
            assertEquals(Migrations.latestVersion(), db.schemaVersion());
            assertEquals(500L, db.<Long>queryOne("SELECT balance FROM balances", r -> r.getLong(1)).longValue());
            assertEquals(0, new HubStore(db).npcs().size());
        }
    }
}
