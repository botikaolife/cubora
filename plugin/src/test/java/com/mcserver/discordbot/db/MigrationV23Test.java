package com.mcserver.discordbot.db;

import org.junit.jupiter.api.Test;

import java.io.File;
import java.nio.file.Files;
import java.sql.Connection;
import java.sql.Statement;
import java.util.List;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MigrationV23Test {

    @Test
    void savedNamesFollowThePlugin() throws Exception {
        File file = Files.createTempDirectory("cubora-v23").resolve("test.db").toFile();
        try (Connection c = new org.sqlite.JDBC().connect("jdbc:sqlite:" + file.getAbsolutePath(), new Properties()); Statement st = c.createStatement()) {
            for (int i = 0; i < 22; i++) for (String sql : Migrations.STEPS.get(i)) st.execute(sql);
            st.execute("INSERT INTO mc_group_rules(group_name, node, world, allow) VALUES ('vip', 'minecord.homes.10', '', 1), ('vip', 'essentials.fly', '', 1)");
            st.execute("INSERT INTO module_settings(key, value, updated_at) VALUES"
                    + " ('a', 'op,setup,minecord,menu', 1), ('b', '&8[&bMinecord&8] %minecord_rank%', 1), ('c', 'world,minecord_islands', 1), ('d', 'other', 1)");
            st.execute("PRAGMA user_version = 22");
        }
        try (Database db = Database.open(file)) {
            assertEquals(List.of("cubora.homes.10", "essentials.fly"), db.query("SELECT node FROM mc_group_rules ORDER BY node", r -> r.getString(1)));
            assertEquals(List.of("op,setup,cubora,menu", "&8[&bCubora&8] %cubora_rank%", "world,minecord_islands", "other"),
                    db.query("SELECT value FROM module_settings ORDER BY key", r -> r.getString(1)));
        }
    }
}
