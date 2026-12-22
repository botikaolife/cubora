package com.mcserver.discordbot.db;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.Properties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class UpgradeCopyTest {

    @TempDir Path dir;

    private Connection raw(File f) throws Exception {
        return new org.sqlite.JDBC().connect("jdbc:sqlite:" + f, new Properties());
    }

    @Test
    void anUpgradeLeavesTheOldDatabaseBesideTheNewOne() throws Exception {
        File file = dir.resolve("minecord.db").toFile();
        try (Connection c = raw(file); Statement st = c.createStatement()) {
            for (int v = 0; v < 5; v++) for (String sql : Migrations.STEPS.get(v)) st.execute(sql);
            st.execute("PRAGMA user_version = 5");
            st.execute("INSERT INTO players(uuid, name, updated_at) VALUES ('a', 'Steve', 1)");
        }
        try (Database db = Database.open(file)) {
            assertEquals(Migrations.latestVersion(), db.schemaVersion());
        }
        File copy = dir.resolve("minecord-before-upgrade-v5.db").toFile();
        assertTrue(copy.isFile());
        try (Connection c = raw(copy); Statement st = c.createStatement(); ResultSet r = st.executeQuery("SELECT name, (SELECT user_version FROM pragma_user_version) FROM players")) {
            assertTrue(r.next());
            assertEquals("Steve", r.getString(1));
            assertEquals(5, r.getInt(2));
        }
    }

    @Test
    void aNewOrCurrentDatabaseIsNotCopied() {
        File file = dir.resolve("minecord.db").toFile();
        Database.open(file).close();
        Database.open(file).close();
        for (String name : dir.toFile().list()) assertFalse(name.contains("before-upgrade"), name);
    }
}
