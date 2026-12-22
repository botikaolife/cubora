package com.mcserver.discordbot.db;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.mcserver.discordbot.game.ops.OpsStore;
import java.io.File;
import java.nio.file.Files;
import java.sql.Connection;
import java.sql.Statement;
import java.util.Properties;
import org.junit.jupiter.api.Test;

class MigrationV19Test {

    @Test
    void upgradesAV18DatabaseAndKeepsItsData() throws Exception {
        File file = new File(Files.createTempDirectory("minecord-v19").toFile(), "minecord.db");
        try (Connection c = new org.sqlite.JDBC().connect("jdbc:sqlite:" + file.getAbsolutePath(), new Properties());
             Statement st = c.createStatement()) {
            for (int i = 0; i < 18; i++) for (String sql : Migrations.STEPS.get(i)) st.execute(sql);
            st.execute("INSERT INTO mc_audit(actor, action, target, detail, created_at) VALUES ('Ana', 'ban', 'Bob', '', 1)");
            st.execute("PRAGMA user_version = 18");
        }
        try (Database db = Database.open(file)) {
            assertEquals(Migrations.latestVersion(), db.schemaVersion());
            assertEquals(1L, db.<Long>queryOne("SELECT COUNT(*) FROM mc_audit", r -> r.getLong(1)).longValue());
            assertEquals(0, new OpsStore(db).open(5).size());
        }
    }
}
