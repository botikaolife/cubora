package com.mcserver.discordbot.game.gameevent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.gameevent.GameEvent.Prize;
import com.mcserver.discordbot.game.gameevent.GameEvent.Repeat;
import com.mcserver.discordbot.game.gameevent.GameEvent.Status;
import com.mcserver.discordbot.game.progress.RewardSpec;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class EventStoreTest {

    private static Prize prize(int place, String text) {
        return new Prize(place, RewardSpec.parse(text.split(" "), 0, n -> true));
    }

    @Test
    void anEventComesBackAsItWas() throws Exception {
        try (Database db = Database.openInMemory()) {
            EventStore s = new EventStore(db, n -> true);
            GameEvent e = s.create(EventType.GOAL, "Dig!", 500, "Admin", 1);
            e.options.put("what", "diamond_ore");
            e.repeat = Repeat.WEEKLY;
            e.minutes = 90;
            e.prizes.addAll(List.of(prize(1, "MONEY 12.50"), prize(0, "ITEM DIAMOND 3"), prize(2, "KEY common 1"), prize(3, "XP 40")));
            UUID ann = UUID.randomUUID();
            e.score(ann, "Ann", 7);
            s.save(e.id, EventStore.row(e));
            s.saveEntries(e.id, EventStore.changed(e), 2);
            assertTrue(EventStore.changed(e).isEmpty(), "stored once");

            GameEvent back = s.open().get(0);
            assertEquals("diamond_ore", back.option("what"));
            assertEquals("mine 1000 diamond ore", back.goal());
            assertEquals(e.prizes, back.prizes);
            assertEquals(90, back.minutes);
            assertEquals(7, back.entries.get(ann).score);

            GameEvent next = s.again(e.copyPlan(), 900, 3);
            GameEvent stored = s.find(next.id);
            assertEquals(Repeat.WEEKLY, stored.repeat);
            assertEquals(e.prizes, stored.prizes);
            assertEquals("diamond_ore", stored.option("what"));
            assertTrue(stored.entries.isEmpty());

            e.status = Status.DONE;
            e.result = "1. Ann";
            e.endedAt = 800;
            s.save(e.id, EventStore.row(e));
            assertEquals(1, s.open().size());
            assertEquals("1. Ann", s.past(5).get(0).result);
            s.removeEntry(e.id, ann);
            assertTrue(s.find(e.id).entries.isEmpty());
        }
    }
}
