package com.mcserver.discordbot.db;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import com.mcserver.discordbot.game.arena.ArenaStore;
import com.mcserver.discordbot.game.arena.GameKind;
import com.mcserver.discordbot.game.clan.ClanStore;
import com.mcserver.discordbot.game.economy.EconomyStore;
import com.mcserver.discordbot.game.gameevent.EventStore;
import com.mcserver.discordbot.game.gameevent.EventType;
import java.io.File;
import java.nio.file.Files;
import java.sql.Connection;
import java.sql.Statement;
import java.util.Properties;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class MigrationV17Test {

    @Test
    void upgradesAV16DatabaseAndKeepsItsData() throws Exception {
        File file = new File(Files.createTempDirectory("minecord-v17").toFile(), "minecord.db");
        UUID steve = UUID.randomUUID();
        try (Connection c = new org.sqlite.JDBC().connect("jdbc:sqlite:" + file.getAbsolutePath(), new Properties());
             Statement st = c.createStatement()) {
            for (int i = 0; i < 16; i++) for (String sql : Migrations.STEPS.get(i)) st.execute(sql);
            st.execute("INSERT INTO mc_clans(id, name, tag, created_at) VALUES (4, 'Wolves', 'WLF', 1)");
            st.execute("INSERT INTO mc_clan_members(uuid, clan_id, name, role, joined_at) VALUES ('" + steve + "', 4, 'Steve', 'LEADER', 1)");
            st.execute("PRAGMA user_version = 16");
        }
        try (Database db = Database.open(file)) {
            assertEquals(Migrations.latestVersion(), db.schemaVersion());
            assertEquals("Wolves", new ClanStore(db, new EconomyStore(db)).load().of(steve).name);
            assertNotNull(new ArenaStore(db).create("Pit", GameKind.DUEL, 1));
            assertNotNull(new EventStore(db, n -> true).find(new EventStore(db, n -> true).create(EventType.SEASON, "Winter", 5, "Admin", 1).id));
        }
    }
}
