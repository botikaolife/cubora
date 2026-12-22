package com.mcserver.discordbot.cross;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.gameevent.EventType;
import com.mcserver.discordbot.game.gameevent.GameEvent;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class GameEventPostTest {

    @Test
    void theTextFollowsTheEvent() {
        GameEvent e = new GameEvent(3, EventType.GOAL, "Dig", 1000, "Admin");
        assertTrue(GameEventText.body(e, "$").contains("Signed up: 0"));
        e.status = GameEvent.Status.RUNNING;
        e.score(UUID.randomUUID(), "_Ann_", 120);
        String body = GameEventText.body(e, "$");
        assertTrue(body.contains("So far: 10%"), body);
        e.score(UUID.randomUUID(), "Bob", 10);
        assertTrue(GameEventText.body(e, "$").contains("So far: 10%"), "no edit for every block");
        assertFalse(GameEventText.top(e, 10).contains("**_Ann_"), "names are not formatting");
        assertEquals(1, GameEventText.top(e, 1).lines().count());
    }

    @Test
    void oneMessagePerEventAndServer() throws Exception {
        try (Database db = Database.openInMemory()) {
            EventPostStore s = new EventPostStore(db);
            s.save(new EventPostStore.Post("1", 7, "2", "3", "a"));
            s.save(new EventPostStore.Post("1", 7, "2", "3", "b"));
            s.save(new EventPostStore.Post("9", 7, "2", "4", "a"));
            assertEquals("b", s.posts("1").get(0).shown());
            s.remove("1", 7);
            assertTrue(s.posts("1").isEmpty());
            assertEquals(1, s.posts("9").size());
        }
    }
}
