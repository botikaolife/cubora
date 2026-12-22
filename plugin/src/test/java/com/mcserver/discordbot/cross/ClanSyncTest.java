package com.mcserver.discordbot.cross;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mcserver.discordbot.db.Database;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ClanSyncTest {

    @Test
    void onlyDifferencesAreSentToDiscord() {
        ClanSync.Change c = ClanSync.Change.between(Set.of("1", "2"), Set.of("2", "3"));
        assertEquals(Set.of("1"), c.give());
        assertEquals(Set.of("3"), c.take());
        assertEquals(new ClanSync.Change(Set.of(), Set.of()), ClanSync.Change.between(Set.of("1"), Set.of("1")));
    }

    @Test
    void linksAreKeptPerServerAndANewRoleStartsEmpty() {
        try (Database db = Database.openInMemory()) {
            ClanSyncStore store = new ClanSyncStore(db);
            store.role("g1", 1, "r1", 10);
            store.role("g2", 1, "r2", 10);
            store.channel("g1", 1, "c1");
            store.gave("g1", 1, "alex");
            store.gave("g1", 1, "alex");
            store.gave("g2", 1, "alex");
            assertEquals(new ClanSyncStore.Link("g1", 1, "r1", "c1"), store.links("g1").get(0));
            store.role("g1", 1, "r9", 20);
            assertEquals(new ClanSyncStore.Link("g1", 1, "r9", "c1"), store.links("g1").get(0), "the channel stays");
            assertTrue(store.holders("g1", 1).isEmpty());
            assertEquals(Set.of("alex"), store.holders("g2", 1));
            store.took("g2", 1, "alex");
            assertTrue(store.holders("g2", 1).isEmpty());
            store.forget("g1", 1);
            assertTrue(store.links("g1").isEmpty());
            assertEquals(1, store.links("g2").size());
        }
    }

    @Test
    void theSlashCommandIsValid() {
        assertEquals(6, ((net.dv8tion.jda.api.interactions.commands.build.SlashCommandData) new ClanCommand(null, null, null, null).getSlashData()).getSubcommands().size());
    }
}
