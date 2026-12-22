package com.mcserver.discordbot.db;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mcserver.discordbot.game.clan.ClanStore;
import com.mcserver.discordbot.game.economy.EconomyStore;
import com.mcserver.discordbot.game.faction.FactionStore;
import java.io.File;
import java.nio.file.Files;
import java.sql.Connection;
import java.sql.Statement;
import java.util.Properties;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class MigrationV16Test {

    @Test
    void upgradesAV15DatabaseAndKeepsItsData() throws Exception {
        File file = new File(Files.createTempDirectory("minecord-v16").toFile(), "minecord.db");
        UUID steve = UUID.randomUUID();
        try (Connection c = new org.sqlite.JDBC().connect("jdbc:sqlite:" + file.getAbsolutePath(), new Properties());
             Statement st = c.createStatement()) {
            for (int i = 0; i < 15; i++) for (String sql : Migrations.STEPS.get(i)) st.execute(sql);
            st.execute("INSERT INTO mc_factions(id, name, created_at) VALUES (7, 'Red', 1)");
            st.execute("INSERT INTO mc_faction_members(uuid, faction_id, name, role) VALUES ('" + steve + "', 7, 'Steve', 'LEADER')");
            st.execute("PRAGMA user_version = 15");
        }
        try (Database db = Database.open(file)) {
            assertEquals(Migrations.latestVersion(), db.schemaVersion());
            assertEquals("Red", new FactionStore(db, new EconomyStore(db)).load().of(steve).name);
            assertTrue(new ClanStore(db, new EconomyStore(db)).create("Wolves", "WLF", steve, "Steve", 0, 1).ok());
        }
    }
}
