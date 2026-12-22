package com.mcserver.discordbot.game.ops;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mcserver.discordbot.db.Database;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.zip.ZipFile;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class BackupFilesTest {

    private static final long NOW = 1_790_000_000L;

    private Path data;
    private BackupFiles files;

    @BeforeEach
    void folder() throws Exception {
        data = Files.createTempDirectory("minecord-backup").resolve("Minecord");
        Files.createDirectories(data.resolve("custom"));
        Files.writeString(data.resolve("config.yml"), "# file\ntoken: \"secret.token\"\nprefix: \"!\"\n");
        Files.writeString(data.resolve("custom/menus.yml"), "menus: {}");
        Files.writeString(data.resolve(AddressMarks.KEY_FILE), "key");
        Files.writeString(data.resolve(Erasures.FILE), "1 a b");
        files = new BackupFiles(data, data.resolve("backups"));
        money(100);
    }

    private void money(int amount) {
        try (Database db = Database.open(data.resolve("minecord.db").toFile())) {
            db.update("INSERT INTO balances(uuid, balance, updated_at) VALUES ('a', ?, 1) ON CONFLICT(uuid) DO UPDATE SET balance = excluded.balance", amount);
        }
    }

    private int money() {
        try (Database db = Database.open(data.resolve("minecord.db").toFile())) {
            return db.queryOne("SELECT balance FROM balances", r -> r.getInt(1));
        }
    }

    private int schema() {
        try (Database db = Database.openInMemory()) {
            return db.schemaVersion();
        }
    }

    private BackupFiles.Info make(String kind, long at, List<BackupFiles.WorldFolder> worlds) throws Exception {
        return files.create(kind, "Ana", "note", "1.0", worlds, 0, at, () -> false);
    }

    @Test
    void neverHoldsSecretsAndKnowsWhenItIsDamaged() throws Exception {
        BackupFiles.Info i = make(BackupFiles.MANUAL, NOW, List.of());
        assertNull(files.verify(i.id()));
        assertEquals(i, files.find(i.id()));
        Path zip = data.resolve("backups/" + i.id() + ".zip");
        try (ZipFile z = new ZipFile(zip.toFile())) {
            assertNotNull(z.getEntry("data/custom/menus.yml"));
            assertNull(z.getEntry("data/" + AddressMarks.KEY_FILE));
            assertNull(z.getEntry("data/" + Erasures.FILE));
            String config = new String(z.getInputStream(z.getEntry("data/config.yml")).readAllBytes());
            assertFalse(config.contains("secret"));
            assertTrue(config.contains("prefix"));
        }
        byte[] bytes = Files.readAllBytes(zip);
        bytes[bytes.length / 2] ^= 1;
        Files.write(zip, bytes);
        assertNotNull(files.verify(i.id()));
        assertThrows(BackupFiles.BackupException.class, () -> files.prepareRestore(i.id(), "Ana", 1000, NOW));
        assertNull(RestoreStep.apply(data, NOW));
    }

    @Test
    void restoringPutsEverythingBackAndKeepsWhatWasThere() throws Exception {
        BackupFiles.Info i = make(BackupFiles.MANUAL, NOW, List.of());
        money(5);
        Files.writeString(data.resolve("config.yml"), "token: \"new.token\"\nprefix: \"?\"\n");
        assertThrows(BackupFiles.BackupException.class, () -> files.prepareRestore(i.id(), "Bob", schema() - 1, NOW), "from a newer version");
        files.prepareRestore(i.id(), "Bob", schema(), NOW + 10);
        assertEquals(i.id(), files.pendingRestore());
        assertEquals(5, money(), "nothing changes before the start");
        RestoreStep.Done d = RestoreStep.apply(data, NOW + 20);
        assertEquals("Bob", d.by());
        assertEquals(NOW, d.made());
        assertEquals(100, money());
        String config = Files.readString(data.resolve("config.yml"));
        assertTrue(config.contains("prefix: \"!\"") && config.contains("new.token"), config);
        assertTrue(Files.exists(d.aside().resolve("minecord.db")));
        assertTrue(Files.exists(data.resolve(Erasures.FILE)));
        assertNull(RestoreStep.apply(data, NOW + 30), "only once");
        assertNull(files.pendingRestore());
    }

    @Test
    void aRestoreCanBeCalledOff() throws Exception {
        BackupFiles.Info i = make(BackupFiles.MANUAL, NOW, List.of());
        money(5);
        files.prepareRestore(i.id(), "Bob", schema(), NOW);
        assertTrue(files.cancelRestore());
        assertFalse(files.cancelRestore());
        assertNull(RestoreStep.apply(data, NOW));
        assertEquals(5, money());
    }

    @Test
    void onlyAutomaticOnesArePruned() throws Exception {
        make(BackupFiles.MANUAL, NOW, List.of());
        for (int n = 1; n <= 3; n++) make(BackupFiles.AUTO, NOW + n * 100, List.of());
        assertEquals(BackupFiles.stamp(NOW + 301), make(BackupFiles.AUTO, NOW + 300, List.of()).id(), "two in one second");
        assertEquals(3, files.prune(1).size());
        List<BackupFiles.Info> left = files.list();
        assertEquals(2, left.size());
        assertEquals(NOW + 300, left.get(0).at(), "the newest stays");
        assertFalse(left.get(1).automatic());
    }

    @Test
    void worldsAreUnpackedBesideTheServer() throws Exception {
        Path world = Files.createDirectories(data.resolveSibling("world/region"));
        Files.writeString(world.resolve("r.0.0.mca"), "chunks");
        Files.writeString(world.resolveSibling("session.lock"), "x");
        BackupFiles.Info i = make(BackupFiles.MANUAL, NOW, List.of(new BackupFiles.WorldFolder("world", world.getParent())));
        assertTrue(i.worlds());
        Path to = files.unpackWorlds(i.id(), 0);
        assertEquals("chunks", Files.readString(to.resolve("world/region/r.0.0.mca")));
        assertFalse(Files.exists(to.resolve("world/session.lock")));
        assertThrows(BackupFiles.BackupException.class, () -> files.unpackWorlds(i.id(), 0), "never over something");
        assertThrows(BackupFiles.BackupException.class, () -> files.create(BackupFiles.MANUAL, "Ana", "", "1", List.of(), Long.MAX_VALUE / 2, NOW + 50, () -> false), "too little space");
        assertThrows(java.io.IOException.class, () -> files.create(BackupFiles.MANUAL, "Ana", "", "1", List.of(), 0, NOW + 60, () -> true));
        try (var s = Files.list(data.resolve("backups"))) {
            assertFalse(s.anyMatch(p -> p.toString().endsWith(".part")), "no halves are left");
        }
    }
}
