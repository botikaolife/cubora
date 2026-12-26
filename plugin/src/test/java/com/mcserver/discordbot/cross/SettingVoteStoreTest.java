package com.mcserver.discordbot.cross;

import com.mcserver.discordbot.cross.SettingVoteStore.Count;
import com.mcserver.discordbot.cross.SettingVoteStore.Status;
import com.mcserver.discordbot.cross.SettingVoteStore.Vote;
import com.mcserver.discordbot.db.Database;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SettingVoteStoreTest {

    private static Vote vote(String topic, String world) {
        return new Vote(0, "g", "c", "", topic, world, true, true, 100, Status.OPEN, "staff");
    }

    @Test
    void everyoneHasOneVoteUntilItEnds() {
        try (Database db = Database.openInMemory()) {
            SettingVoteStore store = new SettingVoteStore(db);
            long id = store.create(vote("NETHER", ""));
            assertTrue(id > 0);
            assertTrue(store.answer(id, "a", true, 50));
            assertTrue(store.answer(id, "b", true, 50));
            assertTrue(store.answer(id, "b", false, 60));
            assertEquals(new Count(1, 1), store.count(id));
            assertFalse(store.answer(id, "c", true, 100), "the time is over");
            assertEquals(1, store.due(100).size());
            assertTrue(store.move(id, Status.OPEN, Status.DONE));
            assertFalse(store.move(id, Status.OPEN, Status.DONE), "counted once only");
            assertFalse(store.answer(id, "c", true, 50));
            assertNull(store.find("other", id));
        }
    }

    @Test
    void oneVoteAboutTheSameThingAtATime() {
        try (Database db = Database.openInMemory()) {
            SettingVoteStore store = new SettingVoteStore(db);
            long id = store.create(vote("PVP", ""));
            assertEquals(-1, store.create(vote("PVP", "")));
            assertTrue(store.create(vote("PVP", "skyblock")) > 0);
            store.move(id, Status.OPEN, Status.DONE);
            assertTrue(store.create(vote("PVP", "")) > 0);
        }
    }

    @Test
    void aTieOrTooFewVotesChangeNothing() {
        assertFalse(new Count(0, 0).passed(1));
        assertFalse(new Count(2, 2).passed(1));
        assertFalse(new Count(2, 0).passed(3));
        assertTrue(new Count(2, 1).passed(3));
    }

    @Test
    void everyTopicHasItsRule() {
        for (SettingVoteCommand.Topic t : SettingVoteCommand.Topic.values()) {
            boolean own = t == SettingVoteCommand.Topic.PVP || t == SettingVoteCommand.Topic.UNLOCKS;
            assertEquals(own, t.rule() == null, t.name());
        }
    }
}
