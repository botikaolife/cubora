package com.mcserver.discordbot.db;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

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

class MigrationV8Test {

    @Test
    void upgradesAV7DatabaseKeepsItsDataAndStoresPunishments() throws Exception {
        File dir = Files.createTempDirectory("minecord-v8").toFile();
        File file = new File(dir, "minecord.db");
        try (Connection c = new org.sqlite.JDBC().connect("jdbc:sqlite:" + file.getAbsolutePath(), new Properties());
             Statement st = c.createStatement()) {
            for (int i = 0; i < 7; i++) for (String sql : Migrations.STEPS.get(i)) st.execute(sql);
            st.execute("INSERT INTO setup_state(key,value,updated_at,updated_by) VALUES ('minecraft.completed','true',1,'x')");
            st.execute("PRAGMA user_version = 7");
        }
        UUID steve = UUID.randomUUID();
        try (Database db = Database.open(file)) {
            assertEquals(Migrations.latestVersion(), db.schemaVersion());
            assertTrue(Migrations.latestVersion() >= 8);
            assertEquals("true", db.queryOne("SELECT value FROM setup_state", r -> r.getString(1)));
            ModStore store = new ModStore(db);
            assertEquals(List.of(), store.history(steve));
            store.add(new Punishment(0, steve, "Steve", null, "console", PunishKind.WARN, "rude", 100, null, null, null));
        }
        try (Database db = Database.open(file)) {
            assertEquals(Migrations.latestVersion(), db.schemaVersion());
            assertEquals(1, new ModStore(db).history(steve).size(), "history survives a restart");
        }
    }

    private static void insert(Database db, String kind, String name, String actor, String reason, Long expires, Long revokedAt, String revokedBy) {
        db.update("INSERT INTO mc_punishments(target_uuid,target_name,actor_name,kind,reason,created_at,expires_at,revoked_at,revoked_by)"
                + " VALUES (?,?,?,?,?,?,?,?,?)", UUID.randomUUID().toString(), name, actor, kind, reason, 100L, expires, revokedAt, revokedBy);
    }

    @Test
    void theTableRefusesRowsTheModelWouldRefuseToRead() {
        try (Database db = Database.openInMemory()) {
            insert(db, "MUTE", "Steve", "console", "ok", 200L, null, null); // valid control row
            assertThrows(DatabaseException.class, () -> insert(db, "KICK", "Steve", "console", "ok", null, null, null), "unknown kind");
            assertThrows(DatabaseException.class, () -> insert(db, "WARN", "Steve", "console", "ok", 200L, null, null), "a warning cannot expire");
            assertThrows(DatabaseException.class, () -> insert(db, "MUTE", "Steve", "console", "ok", 100L, null, null), "a mute must end after it starts");
            assertThrows(DatabaseException.class, () -> insert(db, "MUTE", "", "console", "ok", null, null, null), "blank target name");
            assertThrows(DatabaseException.class, () -> insert(db, "MUTE", "Steve", "", "ok", null, null, null), "blank actor name");
            assertThrows(DatabaseException.class, () -> insert(db, "MUTE", "Steve", "console", "", null, null, null), "blank reason");
            assertThrows(DatabaseException.class, () -> insert(db, "MUTE", "Steve", "console", "ok", null, 150L, null), "revokedAt without revokedBy");
            assertThrows(DatabaseException.class, () -> insert(db, "MUTE", "Steve", "console", "ok", null, null, "Alex"), "revokedBy without revokedAt");
            Long rows = db.queryOne("SELECT COUNT(*) FROM mc_punishments", r -> r.getLong(1));
            assertEquals(1L, rows.longValue());
        }
    }
}
