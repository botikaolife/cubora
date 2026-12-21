package com.mcserver.discordbot.db;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.File;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DatabaseTest {

    @Test
    void freshDatabaseIsMigratedToLatest() {
        try (Database db = Database.openInMemory()) {
            assertEquals(Migrations.latestVersion(), db.schemaVersion());
            // every table from every migration exists and is empty
            for (String table : new String[] {"players", "links", "levels", "mod_actions", "settings", "pvp"}) {
                assertEquals(0, db.queryOne("SELECT COUNT(*) FROM " + table, r -> r.getInt(1)).intValue(), table);
            }
        }
    }

    @Test
    void reopeningAFileKeepsDataAndDoesNotRemigrate(@TempDir Path dir) {
        File file = dir.resolve("minecord.db").toFile();
        try (Database db = Database.open(file)) {
            db.update("INSERT INTO settings(guild_id, key, value) VALUES (?, ?, ?)", "1", "k", "v");
        }
        try (Database db = Database.open(file)) {
            assertEquals(Migrations.latestVersion(), db.schemaVersion());
            assertEquals("v", db.queryOne("SELECT value FROM settings WHERE guild_id = ?", r -> r.getString(1), "1"));
        }
    }

    @Test
    void queryOneReturnsNullWhenNothingMatches() {
        try (Database db = Database.openInMemory()) {
            assertNull(db.queryOne("SELECT value FROM settings WHERE guild_id = ?", r -> r.getString(1), "nope"));
        }
    }

    @Test
    void failedTransactionRollsBack() {
        try (Database db = Database.openInMemory()) {
            assertThrows(IllegalStateException.class, () -> db.transaction(() -> {
                db.update("INSERT INTO settings(guild_id, key, value) VALUES ('1', 'a', 'b')");
                throw new IllegalStateException("boom");
            }));
            assertEquals(0, db.queryOne("SELECT COUNT(*) FROM settings", r -> r.getInt(1)).intValue());
        }
    }

    @Test
    void sqlErrorsSurfaceAsDatabaseException() {
        try (Database db = Database.openInMemory()) {
            assertThrows(DatabaseException.class, () -> db.update("INSERT INTO no_such_table VALUES (1)"));
        }
    }
}
