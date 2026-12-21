package com.mcserver.discordbot.db;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.File;
import java.nio.file.Files;
import java.sql.Connection;
import java.sql.Statement;
import java.util.Properties;
import org.junit.jupiter.api.Test;

class MigrationV6Test {

    @Test
    void upgradesAV5DatabaseWithoutLosingData() throws Exception {
        File dir = Files.createTempDirectory("minecord-v6").toFile();
        File file = new File(dir, "minecord.db");
        try (Connection c = new org.sqlite.JDBC().connect("jdbc:sqlite:" + file.getAbsolutePath(), new Properties());
             Statement st = c.createStatement()) {
            for (int i = 0; i < 5; i++) for (String sql : Migrations.STEPS.get(i)) st.execute(sql);
            st.execute("INSERT INTO homes(uuid,name,world,x,y,z,created_at) VALUES ('u','base','world',1,2,3,10)");
            st.execute("INSERT INTO settings(guild_id,key,value) VALUES ('g','k','v')");
            st.execute("PRAGMA user_version = 5");
        }
        try (Database db = Database.open(file)) {
            assertEquals(Migrations.latestVersion(), db.schemaVersion());
            assertEquals("base", db.queryOne("SELECT name FROM homes", r -> r.getString(1)));
            assertEquals("v", db.queryOne("SELECT value FROM settings WHERE guild_id='g'", r -> r.getString(1)));
            db.update("INSERT INTO module_settings(key,value,updated_at) VALUES ('homes.enabled','false',1)");
            assertEquals("", db.queryOne("SELECT updated_by FROM module_settings", r -> r.getString(1)));
        }
        try (Database db = Database.open(file)) {
            assertEquals(Migrations.latestVersion(), db.schemaVersion());
            assertEquals(1, db.query("SELECT 1 FROM module_settings", r -> 1).size());
        }
    }
}
