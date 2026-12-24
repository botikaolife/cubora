package com.mcserver.discordbot;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.mode.ModeWorlds;
import com.mcserver.discordbot.settings.ModuleCatalog;
import com.mcserver.discordbot.settings.ProfileCodec;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OldNameTest {

    @TempDir
    Path plugins;
    private Path old;
    private Path now;

    @BeforeEach
    void folders() {
        old = plugins.resolve("Minecord");
        now = plugins.resolve("Cubora");
    }

    private static void put(Path file, String text) throws IOException {
        Files.createDirectories(file.getParent());
        Files.writeString(file, text);
    }

    private void server() throws IOException {
        put(old.resolve("minecord.db"), "db");
        put(old.resolve("minecord.db-wal"), "wal");
        put(old.resolve("minecord-before-upgrade-v20.db"), "copy");
        put(old.resolve("custom/menus.yml"), "permission: minecord.staff\n");
        put(old.resolve("backups/unpacked/kits.yml"), "permission: minecord.staff\n");
    }

    private void isMoved() throws IOException {
        assertFalse(Files.exists(old));
        assertEquals("db", Files.readString(now.resolve("cubora.db")));
        assertEquals("wal", Files.readString(now.resolve("cubora.db-wal")));
        assertEquals("copy", Files.readString(now.resolve("cubora-before-upgrade-v20.db")));
        assertEquals("permission: cubora.staff\n", Files.readString(now.resolve("custom/menus.yml")));
        assertEquals("permission: minecord.staff\n", Files.readString(now.resolve("backups/unpacked/kits.yml")), "copies stay as they were");
    }

    @Test
    void theFolderComesAlong() throws IOException {
        server();
        assertTrue(OldName.bringAlong(now));
        isMoved();
        assertFalse(OldName.bringAlong(now), "only once");
    }

    @Test
    void aMoveThatStoppedHalfwayGoesOn() throws IOException {
        server();
        Files.createDirectories(now);
        Files.move(old.resolve("custom"), now.resolve("custom"));
        assertTrue(OldName.bringAlong(now));
        isMoved();

        Files.move(now.resolve("cubora.db"), now.resolve("minecord.db"));
        assertTrue(OldName.bringAlong(now));
        isMoved();
    }

    @Test
    void newerDataIsNeverReplaced() throws IOException {
        server();
        put(now.resolve("cubora.db"), "newer");
        assertFalse(OldName.bringAlong(now));
        assertEquals("newer", Files.readString(now.resolve("cubora.db")));
        assertTrue(Files.exists(old.resolve("minecord.db")));
    }

    @Test
    void aNewServerIsLeftAlone() throws IOException {
        assertFalse(OldName.bringAlong(now));
        assertFalse(Files.exists(now));
    }

    @Test
    void ownersFilesKeepTheirOwnWords() {
        assertEquals("""
                # Cubora ranks, then run /cubora reload. See plugins/Cubora/lang and CUBORA_TOKEN
                permission: cubora.kit.vip
                text: "Welcome to MineCord! discord.gg/minecord, https://github.com/botikaolife/minecord"
                show: "%cubora_balance%"
                run: "console: cubora reload"
                click: "/cubora:home"
                world: minecord_islands
                "Cubora help": "Hilfe"
                """, OldName.text("""
                # MineCord ranks, then run /minecord reload. See plugins/Minecord/lang and MINECORD_TOKEN
                permission: minecord.kit.vip
                text: "Welcome to MineCord! discord.gg/minecord, https://github.com/botikaolife/minecord"
                show: "%minecord_balance%"
                run: "console: minecord reload"
                click: "/minecord:home"
                world: minecord_islands
                "Minecord help": "Hilfe"
                """));
    }

    @Test
    void permissionsAndProfilesFromBefore() {
        assertEquals("cubora.homes.10", OldName.permission("minecord.homes.10"));
        assertEquals("essentials.home", OldName.permission("essentials.home"));
        assertEquals("mine", ProfileCodec.decode("minecord-profile: 1\nid: mine\nname: Mine\n", ModuleCatalog.defaults()).profile().id());
    }

    @Test
    void worldsMadeBeforeKeepTheirName() {
        try (Database db = Database.openInMemory()) {
            db.update("INSERT INTO mc_mode_worlds(kind, world, size, gap, created_at) VALUES ('ISLANDS', 'minecord_islands', 1, 1, 1)");
            db.update("INSERT INTO mc_hub(key, value) VALUES ('world', 'minecord_hub')");
            ModeWorlds.keepNames(db);
            assertEquals("minecord_islands", ModeWorlds.islands());
            assertEquals("cubora_plots", ModeWorlds.plots());
            assertTrue(ModeWorlds.reserved("minecord_hub"));
        } finally {
            ModeWorlds.forgetNames();
        }
    }
}
