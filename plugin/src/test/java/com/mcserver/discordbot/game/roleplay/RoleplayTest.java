package com.mcserver.discordbot.game.roleplay;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.roleplay.RoleplayStore.Status;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class RoleplayTest {

    @Test
    void namesAndDiceAreChecked() {
        for (String ok : List.of("Bob", "Sir John O'Neil", "Émile Zola", "Anna-Lise")) assertTrue(RoleplayRules.validName(ok), ok);
        for (String bad : List.of("", "Al", " Bob", "Bob ", "A  B", "§cBob", "Bob1", "<b>Bob", "x".repeat(25))) assertFalse(RoleplayRules.validName(bad), bad);
        assertEquals(new RoleplayRules.Dice(1, 6), RoleplayRules.dice(null));
        assertEquals(new RoleplayRules.Dice(2, 6), RoleplayRules.dice("2D6"));
        assertEquals(new RoleplayRules.Dice(1, 20), RoleplayRules.dice("20"));
        for (String bad : List.of("0d6", "21d6", "1d1", "1d1001", "d", "x", "99999999999")) assertNull(RoleplayRules.dice(bad), bad);
        assertArrayEquals(new int[] {6, 6}, RoleplayRules.roll(new RoleplayRules.Dice(2, 6), n -> n - 1));
        assertEquals("red text", RoleplayRules.clean("§cred\ntext", 50));
    }

    @Test
    void onePlayedCharacterAtATimeWithUniqueNames() {
        try (Database db = Database.openInMemory()) {
            RoleplayStore store = new RoleplayStore(db);
            UUID a = UUID.randomUUID();
            UUID b = UUID.randomUUID();
            db.update("INSERT INTO players(uuid, name, updated_at) VALUES (?,?,1)", b.toString(), "Steve");
            assertEquals(Status.OK, store.create(a, "Émile", 2, 1));
            assertEquals(Status.TAKEN, store.create(b, "ÉMILE", 2, 1));
            assertEquals(Status.TAKEN, store.create(a, "steve", 2, 1), "no posing as a player");
            assertEquals(Status.OK, store.create(a, "Anna", 2, 1));
            assertEquals(Status.LIMIT, store.create(a, "Third", 2, 1));
            assertEquals("Anna", store.active(a).name());
            assertEquals(Status.OK, store.use(a, "émile"));
            assertEquals(Status.OK, store.bio(a, "A writer"));
            assertEquals("A writer", store.active(a).bio());
            assertEquals(1, store.of(a).stream().filter(RoleplayStore.Character::active).count());
            assertEquals(Status.TAKEN, store.rename(a, "Anna"));
            assertEquals(Status.OK, store.rename(a, "Emile"));
            assertEquals(Status.NONE, store.use(b, "Anna"), "someone else's character");
            assertEquals(Status.OK, store.clear(a, "Emile", "Nameless"));
            assertEquals("", store.active(a).bio());
            assertEquals(Status.OK, store.use(a, null));
            assertNull(store.active(a));
            assertEquals(Status.NONE, store.age(a, "30"));
            assertEquals(Status.OK, store.delete(a, "Anna"));
        }
    }
}
