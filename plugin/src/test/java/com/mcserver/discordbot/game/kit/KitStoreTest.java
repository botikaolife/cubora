package com.mcserver.discordbot.game.kit;

import com.mcserver.discordbot.db.Database;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Claim history on real SQLite, read the way {@code KitService} reads it (through the database thread). */
class KitStoreTest {

    private Database db;
    private KitStore store;
    private final UUID alice = UUID.randomUUID();
    private final UUID bob = UUID.randomUUID();

    @BeforeEach
    void open() {
        db = Database.openInMemory();
        store = new KitStore(db);
    }

    @AfterEach
    void close() {
        db.close();
    }

    private Long last(UUID who, String kit) {
        return store.claims(who).get(kit.toLowerCase(Locale.ROOT));
    }

    @Test
    void onceKitLifecycle() {
        long now = 10_000;
        assertTrue(KitCooldown.ready(last(alice, "starter"), KitCooldown.ONCE, now));
        store.recordClaim(alice, "starter", now);
        assertFalse(KitCooldown.ready(last(alice, "Starter"), KitCooldown.ONCE, now + 999_999));
        assertTrue(KitCooldown.ready(last(bob, "starter"), KitCooldown.ONCE, now), "another player is unaffected");
        assertTrue(store.resetClaim(alice, "STARTER"));
        assertTrue(KitCooldown.ready(last(alice, "starter"), KitCooldown.ONCE, now));
        assertFalse(store.resetClaim(alice, "starter"), "nothing left to reset");
    }

    @Test
    void cooldownKitCountsFromTheLatestClaim() {
        store.recordClaim(alice, "daily", 1_000);
        assertEquals(86_400 - 500, KitCooldown.remaining(last(alice, "daily"), 86_400, 1_500));
        store.recordClaim(alice, "Daily", 90_000);   // same kit, different case: one row, newest wins
        assertEquals(1, store.claims(alice).size());
        assertEquals(86_400 - 10, KitCooldown.remaining(last(alice, "daily"), 86_400, 90_010));
        // an admin changes the kit from once to 24h: the old claim now simply starts a cooldown
        assertEquals(0, KitCooldown.remaining(last(alice, "daily"), 86_400, 90_000 + 86_400));
    }

    @Test
    void claimsAreKeptPerPlayerAndPerKit() {
        store.recordClaim(alice, "daily", 1);
        store.recordClaim(alice, "vip", 2);
        store.recordClaim(bob, "daily", 3);
        assertEquals(Map.of("daily", 1L, "vip", 2L), store.claims(alice));
        assertEquals(Map.of("daily", 3L), store.claims(bob));
        store.resetClaim(alice, "daily");
        assertEquals(Map.of("vip", 2L), store.claims(alice));
        assertEquals(Map.of("daily", 3L), store.claims(bob));
    }

    /** The service queues the claim write with db.async and reads history with db.async too: two quick /kit calls must see it. */
    @Test
    void aWriteQueuedBeforeAReadIsSeenByTheRead() throws Exception {
        db.async(() -> store.recordClaim(alice, "daily", 5_000));
        CompletableFuture<Map<String, Long>> seen = new CompletableFuture<>();
        db.async(() -> seen.complete(store.claims(alice)));
        assertEquals(5_000L, seen.get(5, TimeUnit.SECONDS).get("daily"));
    }

    @Test
    void resetAllForgetsEveryClaimOfOnePlayerAndCountsThem() {
        store.recordClaim(alice, "starter", 100);
        store.recordClaim(alice, "daily", 200);
        store.recordClaim(bob, "starter", 300);
        assertEquals(2, store.resetAll(alice));
        assertTrue(store.claims(alice).isEmpty());
        assertEquals(Map.of("starter", 300L), store.claims(bob), "another player keeps their claims");
        assertEquals(0, store.resetAll(alice), "nothing left to reset");
        assertEquals(0, store.resetAll(UUID.randomUUID()), "a player who never claimed anything");
    }

    @Test
    void resetOneKitLeavesTheOthersAndWorksForAKitThatIsNoLongerConfigured() {
        store.recordClaim(alice, "starter", 100);
        store.recordClaim(alice, "OldEventKit", 200);
        assertTrue(store.resetClaim(alice, "oldeventkit"), "the id is matched without case, no kits.yml needed");
        assertEquals(Map.of("starter", 100L), store.claims(alice));
        assertFalse(store.resetClaim(bob, "starter"), "bob never claimed it");
        assertEquals(Map.of("starter", 100L), store.claims(alice), "bob's reset did not touch alice");
    }
}
