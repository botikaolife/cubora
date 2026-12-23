package com.mcserver.discordbot.game.hub;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.SavedLocation;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class HubStoreTest {

    private final Database db = Database.openInMemory();
    private final HubStore store = new HubStore(db);

    @Test
    void keepsFiguresPlacesAndValues() {
        SavedLocation at = new SavedLocation("minecord_hub", 1.5, 65, -2.5, 90, 0);
        HubNpc n = new HubNpc("spleef", "snow_golem", HubAction.parse("game spleef"), "§bSpleef", "Dig", at, 3, false);
        store.save(n);
        assertEquals(List.of(n), store.npcs());
        store.save(n.hide());
        assertTrue(store.npcs().get(0).hidden());
        db.update("INSERT INTO mc_hub_npcs(id, look, action, name, place) VALUES ('odd', 'cow', 'fly away', 'x', 'nowhere')");
        assertEquals(1, store.npcs().size());
        store.delete("spleef");
        assertEquals(0, store.npcs().size());

        UUID u = UUID.randomUUID();
        assertNull(store.place(u));
        store.place(u, at);
        assertEquals(at, store.place(u));
        assertNull(store.get("spawn"));
        store.put("spawn", "a");
        store.put("spawn", "b");
        assertEquals("b", store.get("spawn"));
    }

    @Test
    void keepsTheBestRunAndRanksEarlierOnesFirst() {
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        store.ran(a, "Ann", 12, 100);
        store.ran(a, "Ann", 30, 200);
        store.ran(a, "Anna", 7, 300);
        store.ran(b, "Bob", 30, 250);
        assertEquals(30, store.best(a));
        assertEquals(0, store.best(UUID.randomUUID()));
        assertEquals(List.of(new HubStore.Best(a, "Anna", 30), new HubStore.Best(b, "Bob", 30)), store.top(5));
        assertEquals(49L, db.<Long>queryOne("SELECT jumps FROM mc_hub_runs WHERE uuid = ?", r -> r.getLong(1), a.toString()).longValue());
    }

    @Test
    void remembersWhichParkourBlocksStand() {
        JumpCourse.Cell c = new JumpCourse.Cell(1, 80, -3);
        store.standing("w", c, true);
        store.standing("w", c, true);
        assertEquals(List.of(c), store.standing("w"));
        store.standing("w", c, false);
        assertEquals(List.of(), store.standing("w"));
    }

    @Test
    void readsWhatAClickDoes() {
        for (String s : List.of("survival", "games", "parkour", "world my world", "game spleef", "command warp shop")) assertEquals(s, HubAction.parse(s).text());
        assertEquals("command warp shop", HubAction.parse("command /warp shop").text());
        assertEquals("game tntrun", HubAction.parse("GAME TNT Run").text());
        for (String s : new String[] {null, "", "world", "game chess", "command", "command /", "survival now", "op me"}) assertNull(HubAction.parse(s), s);
    }
}
