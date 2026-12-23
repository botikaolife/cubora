package com.mcserver.discordbot.game.friend;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mcserver.discordbot.db.Database;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class FriendTest {

    private final UUID a = UUID.randomUUID();
    private final UUID b = UUID.randomUUID();
    private final UUID c = UUID.randomUUID();

    @Test
    void friendshipCountsForBothSidesAndClosesTheRequests() {
        FriendBook book = new FriendBook();
        book.name(b, "Bea");
        book.request(a, b, 1);
        book.request(b, a, 2);
        assertEquals(List.of(a), book.requestsTo(b));
        assertEquals(List.of(b), book.requestsFrom(a));
        book.befriend(a, b);
        assertTrue(book.areFriends(a, b) && book.areFriends(b, a));
        assertTrue(book.requestsTo(b).isEmpty() && book.requestsTo(a).isEmpty());
        assertEquals(b, book.named(book.of(a), "bea"));
        assertNull(book.named(book.of(a), "nobody"));
        assertTrue(book.unfriend(b, a));
        assertFalse(book.areFriends(a, b));
        assertFalse(book.unfriend(b, a));
    }

    @Test
    void storedOncePerPairWhoeverAskedAndOldRequestsGo() {
        try (Database db = Database.openInMemory()) {
            FriendStore store = new FriendStore(db);
            db.update("INSERT INTO players(uuid, name, updated_at) VALUES (?, 'Bea', 1)", b.toString());
            store.request(a, b, 100);
            store.request(a, b, 200);
            store.request(c, a, 10);
            store.request(c, b, 100);
            FriendBook book = store.load(50);
            assertEquals(List.of(a, c), book.requestsTo(b));
            assertTrue(book.requestsTo(a).isEmpty(), "too old");
            assertEquals("Bea", book.name(b));

            store.befriend(b, a, 300);
            store.befriend(a, b, 301);
            assertEquals(1, (int) db.queryOne("SELECT COUNT(*) FROM mc_friends", r -> r.getInt(1)));
            book = store.load(50);
            assertTrue(book.areFriends(a, b));
            assertEquals(List.of(c), book.requestsTo(b));
            store.unfriend(a, b);
            assertFalse(store.load(50).areFriends(a, b));
        }
    }
}
