package com.mcserver.discordbot.db;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mcserver.discordbot.game.log.LogEntry;
import com.mcserver.discordbot.game.log.LogKind;
import com.mcserver.discordbot.game.log.LogStore;
import com.mcserver.discordbot.game.mod.ModStore;
import com.mcserver.discordbot.game.mod.PunishKind;
import com.mcserver.discordbot.game.mod.Punishment;
import java.io.File;
import java.nio.file.Files;
import java.sql.Connection;
import java.sql.Statement;
import java.util.List;
import java.util.Properties;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class MigrationV9Test {

    @Test
    void upgradesAV8DatabaseKeepsItsDataAndStoresActivity() throws Exception {
        File dir = Files.createTempDirectory("minecord-v9").toFile();
        File file = new File(dir, "minecord.db");
        UUID steve = UUID.randomUUID();
        try (Connection c = new org.sqlite.JDBC().connect("jdbc:sqlite:" + file.getAbsolutePath(), new Properties());
             Statement st = c.createStatement()) {
            for (int i = 0; i < 8; i++) for (String sql : Migrations.STEPS.get(i)) st.execute(sql);
            st.execute("INSERT INTO mc_punishments(target_uuid,target_name,actor_name,kind,reason,created_at)"
                    + " VALUES ('" + steve + "','Steve','console','WARN','rude',100)");
            st.execute("PRAGMA user_version = 8");
        }
        try (Database db = Database.open(file)) {
            assertEquals(Migrations.latestVersion(), db.schemaVersion());
            assertTrue(Migrations.latestVersion() >= 9);
            assertEquals(1, new ModStore(db).history(steve).size(), "the v8 data is still there");
            LogStore store = new LogStore(db);
            assertEquals(0, store.countAll());
            store.add(new LogEntry(0, LogKind.JOIN, steve, "Steve", "", "world", 1, 2, 3, 500));
        }
        try (Database db = Database.open(file)) {
            assertEquals(1, new LogStore(db).count(steve), "activity survives a restart");
            assertEquals(1, new ModStore(db).history(steve).size());
        }
    }

    private static void insert(Database db, String name, String kind, String detail, String world, Integer x, Integer y, Integer z, long at) {
        db.update("INSERT INTO mc_activity(player_uuid,player_name,kind,detail,world,x,y,z,created_at) VALUES (?,?,?,?,?,?,?,?,?)",
                UUID.randomUUID().toString(), name, kind, detail, world, x, y, z, at);
    }

    @Test
    void theTableRefusesRowsTheModelWouldRefuseToRead() {
        try (Database db = Database.openInMemory()) {
            insert(db, "Steve", "JOIN", "", "world", 1, 2, 3, 100); // valid, with a place
            insert(db, "Steve", "QUIT", "", null, null, null, null, 100); // valid, no place
            insert(db, "Steve", "COMMAND", "x".repeat(200), null, null, null, null, 0); // exactly the limit, time 0
            assertThrows(DatabaseException.class, () -> insert(db, "Steve", "KICK", "", null, null, null, null, 100), "unknown kind");
            assertThrows(DatabaseException.class, () -> insert(db, "", "JOIN", "", null, null, null, null, 100), "blank player name");
            assertThrows(DatabaseException.class, () -> insert(db, "Steve", "COMMAND", "x".repeat(201), null, null, null, null, 100), "detail over the limit");
            assertThrows(DatabaseException.class, () -> insert(db, "Steve", "JOIN", "", "  ", 1, 2, 3, 100), "blank world");
            assertThrows(DatabaseException.class, () -> insert(db, "Steve", "JOIN", "", "world", null, 2, 3, 100), "world without x");
            assertThrows(DatabaseException.class, () -> insert(db, "Steve", "JOIN", "", "world", 1, null, 3, 100), "world without y");
            assertThrows(DatabaseException.class, () -> insert(db, "Steve", "JOIN", "", "world", 1, 2, null, 100), "world without z");
            assertThrows(DatabaseException.class, () -> insert(db, "Steve", "JOIN", "", null, 1, 2, 3, 100), "coordinates without a world");
            assertThrows(DatabaseException.class, () -> insert(db, "Steve", "JOIN", "", null, null, null, null, -1), "negative time");
            assertEquals(3L, db.queryOne("SELECT COUNT(*) FROM mc_activity", r -> r.getLong(1)).longValue());
        }
    }

    @Test
    void listsOfRowsAreIndexedByPlayer() {
        try (Database db = Database.openInMemory()) {
            List<String> idx = db.query("SELECT name FROM sqlite_master WHERE type='index' AND tbl_name='mc_activity'", r -> r.getString(1));
            assertTrue(idx.contains("idx_activity_player"), idx.toString());
            assertTrue(idx.contains("idx_activity_created"), idx.toString());
        }
    }
}
