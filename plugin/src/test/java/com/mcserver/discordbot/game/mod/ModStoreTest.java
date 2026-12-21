package com.mcserver.discordbot.game.mod;

import com.mcserver.discordbot.db.Database;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The punishment table on real in-memory SQLite. */
class ModStoreTest {

    private static final long NOW = 1_800_000_000L;
    private Database db;
    private ModStore store;
    private final UUID steve = UUID.randomUUID();
    private final UUID alex = UUID.randomUUID();

    @BeforeEach
    void open() {
        db = Database.openInMemory();
        store = new ModStore(db);
    }

    @AfterEach
    void close() {
        db.close();
    }

    private Punishment mute(UUID target, long created, Long expires) {
        return new Punishment(0, target, "Name", alex, "Alex", PunishKind.MUTE, "spam", created, expires, null, null);
    }

    private Punishment warn(UUID target, long created) {
        return new Punishment(0, target, "Name", null, "console", PunishKind.WARN, "rude", created, null, null, null);
    }

    @Test
    void addReturnsTheStoredRowWithAnIdAndKeepsEveryField() {
        Punishment a = store.add(mute(steve, NOW, NOW + 600));
        Punishment b = store.add(warn(steve, NOW + 1));
        assertTrue(a.id() > 0);
        assertEquals(a.id() + 1, b.id());
        assertEquals(a, store.get(a.id()));
        assertEquals(b, store.get(b.id()));
        assertEquals(alex, store.get(a.id()).actor());
        assertNull(store.get(b.id()).actor(), "the console has no uuid");
        assertEquals("console", store.get(b.id()).actorName());
        assertNull(store.get(9_999));
    }

    @Test
    void historyIsOldestFirstPerPlayerAndKeepsRevokedRows() {
        Punishment a = store.add(mute(steve, NOW, null));
        store.add(warn(alex, NOW));
        Punishment c = store.add(warn(steve, NOW + 5));
        assertTrue(store.revoke(a.id(), NOW + 10, "Alex"));
        List<Punishment> history = store.history(steve);
        assertEquals(List.of(a.id(), c.id()), history.stream().map(Punishment::id).toList());
        assertTrue(history.get(0).revoked());
        assertEquals("Alex", history.get(0).revokedBy());
        assertEquals(NOW + 10, history.get(0).revokedAt());
        assertEquals(1, store.history(alex).size(), "another player's rows are not mixed in");
    }

    @Test
    void liveMutesSkipEndedAndRevokedAndWarnings() {
        Punishment timed = store.add(mute(steve, NOW, NOW + 600));
        Punishment perm = store.add(mute(steve, NOW, null));
        Punishment ended = store.add(mute(steve, NOW - 1_000, NOW - 500));
        Punishment lifted = store.add(mute(steve, NOW, null));
        store.add(warn(steve, NOW));
        store.revoke(lifted.id(), NOW, "Alex");
        List<Long> live = store.liveMutes(steve, NOW).stream().map(Punishment::id).toList();
        assertEquals(List.of(timed.id(), perm.id()), live);
        assertFalse(live.contains(ended.id()));
        assertEquals(List.of(perm.id()), store.liveMutes(steve, NOW + 600).stream().map(Punishment::id).toList(),
                "a mute that ends exactly now is over (same as Punishment.active)");
    }

    @Test
    void revokeKeepsTheFirstRevokeAndReportsUnknownIds() {
        Punishment a = store.add(warn(steve, NOW));
        assertTrue(store.revoke(a.id(), NOW + 1, "Alex"));
        assertFalse(store.revoke(a.id(), NOW + 2, "Sam"), "already lifted");
        assertEquals("Alex", store.get(a.id()).revokedBy());
        assertEquals(NOW + 1, store.get(a.id()).revokedAt());
        assertFalse(store.revoke(9_999, NOW, "Alex"));
    }

    @Test
    void warningsCountUntilRevoked() {
        store.add(warn(steve, NOW - 10_000_000));
        Punishment b = store.add(warn(steve, NOW));
        store.add(warn(alex, NOW));
        store.add(mute(steve, NOW, null));
        assertEquals(2, store.activeWarnings(steve), "an old warning still counts, and a mute is not a warning");
        store.revoke(b.id(), NOW, "Alex");
        assertEquals(1, store.activeWarnings(steve));
        assertEquals(0, store.activeWarnings(UUID.randomUUID()));
    }

    @Test
    void revokeLiveMutesLiftsEveryOneInForceAndNothingElse() {
        Punishment timed = store.add(mute(steve, NOW, NOW + 600));
        Punishment perm = store.add(mute(steve, NOW, null));
        Punishment ended = store.add(mute(steve, NOW - 1_000, NOW - 500));
        Punishment warning = store.add(warn(steve, NOW));
        Punishment other = store.add(mute(alex, NOW, null));
        List<Punishment> lifted = store.revokeLiveMutes(steve, NOW, "Sam");
        assertEquals(List.of(timed.id(), perm.id()), lifted.stream().map(Punishment::id).toList());
        assertTrue(lifted.stream().allMatch(p -> p.revoked() && p.revokedBy().equals("Sam") && p.revokedAt() == NOW));
        assertEquals(List.of(), store.liveMutes(steve, NOW));
        assertFalse(store.get(ended.id()).revoked(), "an ended mute is left as it was");
        assertFalse(store.get(warning.id()).revoked(), "a warning is not a mute");
        assertFalse(store.get(other.id()).revoked(), "another player is untouched");
        assertEquals(List.of(), store.revokeLiveMutes(steve, NOW, "Sam"), "nothing left to lift");
    }
}
