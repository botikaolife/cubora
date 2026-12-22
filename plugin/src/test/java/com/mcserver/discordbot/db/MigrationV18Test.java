package com.mcserver.discordbot.db;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.mcserver.discordbot.game.custom.AutoStore;
import java.io.File;
import java.nio.file.Files;
import java.sql.Connection;
import java.sql.Statement;
import java.util.Properties;
import org.junit.jupiter.api.Test;

class MigrationV18Test {

    @Test
    void upgradesAV17DatabaseAndKeepsItsData() throws Exception {
        File file = new File(Files.createTempDirectory("minecord-v18").toFile(), "minecord.db");
        try (Connection c = new org.sqlite.JDBC().connect("jdbc:sqlite:" + file.getAbsolutePath(), new Properties());
             Statement st = c.createStatement()) {
            for (int i = 0; i < 17; i++) for (String sql : Migrations.STEPS.get(i)) st.execute(sql);
            st.execute("INSERT INTO mc_play_rewards(source, uuid, label, reward, created_at) VALUES ('match:1', 'u', 'win', '$5', 1)");
            st.execute("PRAGMA user_version = 17");
        }
        try (Database db = Database.open(file)) {
            assertEquals(Migrations.latestVersion(), db.schemaVersion());
            assertEquals(1L, db.<Long>queryOne("SELECT COUNT(*) FROM mc_play_rewards", r -> r.getLong(1)).longValue());
            assertEquals(0, new AutoStore(db).states().size());
        }
    }
}
