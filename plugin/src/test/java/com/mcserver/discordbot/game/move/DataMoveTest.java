package com.mcserver.discordbot.game.move;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.economy.EconomyStore;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DataMoveTest {

    private static final UUID STEVE = UUID.fromString("00000000-0000-4000-8000-000000000001");
    private static final UUID ALEX = UUID.fromString("00000000-0000-4000-8000-000000000002");
    private static final String WORLD_ID = "11111111-2222-3333-4444-555555555555";
    private static final Map<String, String> WORLDS = Map.of("world", "world", WORLD_ID, "world");

    @TempDir Path dir;

    private Incoming essentials() throws IOException {
        Files.createDirectories(dir.resolve("userdata"));
        Files.createDirectories(dir.resolve("warps"));
        Files.writeString(dir.resolve("userdata").resolve(STEVE + ".yml"), """
                last-account-name: Steve
                money: '1234.567'
                homes:
                  home:
                    world: %s
                    world-name: world
                    x: 1.5
                    y: 64.0
                    z: -3.5
                    yaw: 90.0
                    pitch: 10.0
                  Home:
                    world: world
                    x: 2
                    y: 64
                    z: 2
                  my base!:
                    world: %s
                    x: 9
                    y: 70
                    z: 9
                  lost:
                    world: gone
                    x: 0
                    y: 0
                    z: 0
                """.formatted(WORLD_ID, WORLD_ID));
        Files.writeString(dir.resolve("userdata").resolve(ALEX + ".yml"), "lastAccountName: Alex\nmoney: '-5'\n");
        Files.writeString(dir.resolve("userdata").resolve("npc.yml"), "money: '99'\n");
        Files.writeString(dir.resolve("userdata").resolve(new UUID(0, 3) + ".yml"), "money: 'lots'\n");
        Files.writeString(dir.resolve("userdata").resolve(new UUID(0, 4) + ".yml"), "money: [oops\n");
        Files.writeString(dir.resolve("warps").resolve("shop.yml"), "name: Shop\nworld-name: world\nworld: " + WORLD_ID + "\nx: 5\ny: 65\nz: 5\nyaw: 0\npitch: 0\n");
        return EssentialsFiles.read(dir, WORLDS::get);
    }

    @Test
    void readsHomesWarpsAndMoney() throws IOException {
        Incoming in = essentials();
        assertEquals(2, in.accounts());
        assertEquals(123_456, in.money(), "rounded down, and a debt counts as nothing");
        assertEquals(List.of("home", "Home_2", "my_base_"), in.people.stream().filter(p -> p.id().equals(STEVE)).findFirst().orElseThrow().homes().keySet().stream().toList());
        assertEquals(List.of("Shop"), List.copyOf(in.warps.keySet()));
        assertEquals(1, in.lostPlaces);
        assertEquals(2, in.problems.size(), in.problems.toString());
    }

    @Test
    void keepsWhatIsThereUnlessAskedToReplaceIt() throws IOException {
        Incoming in = essentials();
        try (Database db = Database.openInMemory()) {
            EconomyStore money = new EconomyStore(db);
            money.set(STEVE, 500, "test", "");
            MoveStore store = new MoveStore(db, money);
            MoveStore.Done first = store.write(in, false, "admin", 10);
            assertEquals(new MoveStore.Done(1, 3, 1, 1), first);
            assertEquals(500L, money.find(STEVE));
            assertEquals(0L, money.find(ALEX), "an empty account, so no starting balance on top");
            assertEquals(new MoveStore.Done(0, 0, 0, 6), store.write(in, false, "admin", 11), "twice changes nothing");
            store.write(in, true, "admin", 12);
            assertEquals(123_456L, money.find(STEVE));
            EconomyStore.LogEntry line = money.history(STEVE, 1, 0).get(0);
            assertEquals("IMPORT", line.type());
            assertEquals("Steve", db.queryOne("SELECT name FROM players WHERE uuid = ?", r -> r.getString(1), STEVE.toString()));
        }
    }

    @Test
    void amounts() {
        assertEquals(1050L, EssentialsFiles.cents("10.5"));
        assertEquals(0L, EssentialsFiles.cents("-3"));
        assertNull(EssentialsFiles.cents("1e40"));
        assertNull(EssentialsFiles.cents("NaN"));
    }

    @Test
    void exportsEveryTableAndLeavesDiscordOut() throws IOException {
        try (Database db = Database.openInMemory()) {
            new MoveStore(db, new EconomyStore(db)).write(essentials(), false, "admin", 10);
            db.update("INSERT INTO links(uuid, discord_id, linked_at) VALUES (?,?,?)", STEVE.toString(), "123456789012345678", 1);
            for (boolean json : new boolean[] {false, true}) {
                Path out = dir.resolve(json ? "json" : "csv");
                Map<String, Integer> rows = ExportWriter.write(db, out, json);
                assertEquals(MoveStore.exports().keySet(), rows.keySet());
                assertEquals(3, rows.get("homes"));
                for (String t : rows.keySet()) assertFalse(Files.readString(out.resolve(t + (json ? ".json" : ".csv"))).contains("123456789012345678"), t);
            }
            assertTrue(Files.readString(dir.resolve("csv/players.csv")).startsWith("uuid,name,balance_cents,"));
        }
    }

    @Test
    void cellsAreSafeForSpreadsheets() {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("a", "=1+1");
        row.put("b", "x,\"y\"");
        row.put("c", -5);
        row.put("d", null);
        assertEquals("a,b,c,d\n'=1+1,\"x,\"\"y\"\"\",-5,\n", ExportWriter.csv(List.of(row)));
    }
}
