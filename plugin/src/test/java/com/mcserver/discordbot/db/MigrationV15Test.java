package com.mcserver.discordbot.db;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mcserver.discordbot.game.economy.EconomyStore;
import com.mcserver.discordbot.game.faction.FactionStore;
import java.io.File;
import java.nio.file.Files;
import java.sql.Connection;
import java.sql.Statement;
import java.util.Properties;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class MigrationV15Test {

    @Test
    void upgradesAV14DatabaseAndKeepsItsData() throws Exception {
        File file = new File(Files.createTempDirectory("minecord-v15").toFile(), "minecord.db");
        UUID steve = UUID.randomUUID();
        try (Connection c = new org.sqlite.JDBC().connect("jdbc:sqlite:" + file.getAbsolutePath(), new Properties());
             Statement st = c.createStatement()) {
            for (int i = 0; i < 14; i++) for (String sql : Migrations.STEPS.get(i)) st.execute(sql);
            st.execute("INSERT INTO players(uuid, name, updated_at) VALUES ('" + steve + "', 'Steve', 1)");
            st.execute("PRAGMA user_version = 14");
        }
        try (Database db = Database.open(file)) {
            assertEquals(Migrations.latestVersion(), db.schemaVersion());
            assertEquals("Steve", db.queryOne("SELECT name FROM players", r -> r.getString(1)));
            assertTrue(new FactionStore(db, new EconomyStore(db)).create("Red", steve, "Steve", 0, 1) > 0);
        }
    }
}
