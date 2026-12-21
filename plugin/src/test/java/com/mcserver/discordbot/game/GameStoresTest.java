package com.mcserver.discordbot.game;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.economy.EconomyStore;
import com.mcserver.discordbot.game.home.HomeStore;
import com.mcserver.discordbot.game.kit.KitStore;
import com.mcserver.discordbot.game.stats.StatsStore;
import com.mcserver.discordbot.game.teleport.WarpStore;
import com.mcserver.discordbot.game.util.Money;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GameStoresTest {

    private Database db;
    private final UUID alice = UUID.randomUUID();
    private final UUID bob = UUID.randomUUID();

    @BeforeEach
    void open() {
        db = Database.openInMemory();
    }

    @AfterEach
    void close() {
        db.close();
    }

    /** Waits until everything queued with Database.async has run. */
    private void flush() throws Exception {
        CompletableFuture<Void> done = new CompletableFuture<>();
        db.async(() -> done.complete(null));
        done.get(5, TimeUnit.SECONDS);
    }

    // ---- economy

    @Test
    void payingSomeoneWithoutAnAccountStillGivesThemTheStartingBalance() {
        EconomyStore eco = new EconomyStore(db);
        assertTrue(eco.transfer(alice, bob, 2_500, "test", 10_000).ok());
        assertEquals(7_500, eco.find(alice));
        assertEquals(12_500, eco.find(bob));
    }

    @Test
    void loweringABalanceIsLoggedAsOutgoing() {
        EconomyStore eco = new EconomyStore(db);
        eco.ensureAccount(alice, 50_000);
        eco.set(alice, 10_000, "admin", "ADMIN_SET");
        EconomyStore.LogEntry down = eco.history(alice, 1, 0).get(0);
        assertEquals(alice.toString(), down.fromUuid());
        assertEquals("", down.toUuid());
        assertEquals(40_000, down.amount());
        assertEquals(10_000, down.fromAfter());
        eco.set(alice, 30_000, "admin", "ADMIN_SET");
        assertEquals(alice.toString(), eco.history(alice, 1, 0).get(0).toUuid());
    }

    @Test
    void anErrorInsideATransactionRollsBack() {
        EconomyStore eco = new EconomyStore(db);
        eco.ensureAccount(alice, 10_000);
        try {
            db.transaction(() -> {
                db.update("UPDATE balances SET balance = 0 WHERE uuid = ?", alice.toString());
                throw new AssertionError("boom");
            });
        } catch (AssertionError expected) {
            // thrown on purpose
        }
        assertEquals(10_000, eco.find(alice));
    }

    @Test
    void startingBalanceIsGrantedOnce() {
        EconomyStore eco = new EconomyStore(db);
        assertEquals(10_000, eco.ensureAccount(alice, 10_000));
        assertEquals(10_000, eco.ensureAccount(alice, 99_999)); // second call does not top up
        assertEquals(10_000, eco.find(alice));
    }

    @Test
    void transferMovesMoneyAndLogsIt() {
        EconomyStore eco = new EconomyStore(db);
        eco.ensureAccount(alice, 10_000);
        eco.ensureAccount(bob, 0);
        EconomyStore.Result r = eco.transfer(alice, bob, 2_500, "test");
        assertTrue(r.ok());
        assertEquals(7_500, eco.find(alice));
        assertEquals(2_500, eco.find(bob));
        List<EconomyStore.LogEntry> history = eco.history(alice, 10, 0);
        assertEquals("PAY", history.get(0).type());
        assertEquals(2_500, history.get(0).amount());
    }

    @Test
    void transferWithoutFundsChangesNothing() {
        EconomyStore eco = new EconomyStore(db);
        eco.ensureAccount(alice, 1_000);
        eco.ensureAccount(bob, 500);
        EconomyStore.Result r = eco.transfer(alice, bob, 1_001, "test");
        assertEquals(EconomyStore.Status.INSUFFICIENT_FUNDS, r.status());
        assertEquals(1_000, eco.find(alice));
        assertEquals(500, eco.find(bob));
        assertTrue(eco.history(alice, 10, 0).stream().noneMatch(e -> e.type().equals("PAY")));
    }

    @Test
    void transferRejectsSelfAndNonPositive() {
        EconomyStore eco = new EconomyStore(db);
        eco.ensureAccount(alice, 1_000);
        assertEquals(EconomyStore.Status.INVALID, eco.transfer(alice, alice, 100, "").status());
        assertEquals(EconomyStore.Status.INVALID, eco.transfer(alice, bob, 0, "").status());
        assertEquals(EconomyStore.Status.INVALID, eco.transfer(alice, bob, -5, "").status());
        assertEquals(1_000, eco.find(alice));
    }

    @Test
    void receiverCannotExceedTheCap() {
        EconomyStore eco = new EconomyStore(db);
        eco.ensureAccount(alice, 1_000);
        eco.set(bob, Money.MAX_CENTS, "admin", "");
        EconomyStore.Result r = eco.transfer(alice, bob, 1, "test");
        assertEquals(EconomyStore.Status.RECEIVER_FULL, r.status());
        assertEquals(1_000, eco.find(alice));
        assertEquals(Money.MAX_CENTS, eco.find(bob));
    }

    @Test
    void swapIsAllOrNothing() {
        EconomyStore eco = new EconomyStore(db);
        eco.ensureAccount(alice, 1_000);
        eco.ensureAccount(bob, 300);
        // bob offers more than he has: nothing moves, not even alice's side
        assertEquals(EconomyStore.Status.INSUFFICIENT_FUNDS, eco.swap(alice, bob, 500, 400, "trade").status());
        assertEquals(1_000, eco.find(alice));
        assertEquals(300, eco.find(bob));
        assertTrue(eco.swap(alice, bob, 500, 300, "trade").ok());
        assertEquals(800, eco.find(alice));
        assertEquals(500, eco.find(bob));
    }

    @Test
    void depositWithdrawAndTop() {
        EconomyStore eco = new EconomyStore(db);
        eco.ensureAccount(alice, 0);
        eco.ensureAccount(bob, 0);
        assertTrue(eco.deposit(alice, 5_000, "ADMIN_GIVE", "console", "").ok());
        assertTrue(eco.deposit(bob, 9_000, "ADMIN_GIVE", "console", "").ok());
        assertEquals(EconomyStore.Status.INSUFFICIENT_FUNDS, eco.withdraw(alice, 5_001, "ADMIN_TAKE", "console", "").status());
        assertTrue(eco.withdraw(alice, 1_000, "ADMIN_TAKE", "console", "").ok());
        List<EconomyStore.TopEntry> top = eco.top(10, 0);
        assertEquals(bob, top.get(0).uuid());
        assertEquals(4_000, top.get(1).balance());
        assertEquals(13_000, eco.totals()[1]);
        assertEquals(2, eco.totals()[0]);
    }

    // ---- homes

    @Test
    void homesPersistAndKeepCaseInsensitiveNames() throws Exception {
        HomeStore homes = new HomeStore(db);
        homes.load(alice); // marks the (empty) set as loaded
        assertTrue(homes.isLoaded(alice));
        homes.set(alice, "Base", new SavedLocation("world", 1, 64, 2, 90f, 0f));
        homes.set(alice, "farm", new SavedLocation("world_nether", 8, 70, 9, 0f, 0f));
        homes.set(alice, "BASE", new SavedLocation("world", 5, 65, 6, 0f, 0f)); // same home, moved
        flush();
        assertEquals(2, homes.count(alice));

        HomeStore fresh = new HomeStore(db);
        fresh.load(alice);
        assertEquals(List.of("Base", "farm"), fresh.names(alice));
        assertEquals(5, fresh.get(alice, "base").x());
        assertNull(fresh.get(bob, "base"));
    }

    @Test
    void homesRenameAndDelete() throws Exception {
        HomeStore homes = new HomeStore(db);
        homes.load(alice);
        homes.set(alice, "a", new SavedLocation("w", 0, 0, 0, 0, 0));
        homes.set(alice, "b", new SavedLocation("w", 1, 1, 1, 0, 0));
        assertFalse(homes.rename(alice, "a", "b"));      // taken
        assertFalse(homes.rename(alice, "zzz", "c"));    // missing
        assertTrue(homes.rename(alice, "a", "c"));
        assertTrue(homes.delete(alice, "B"));
        assertFalse(homes.delete(alice, "b"));
        flush();
        HomeStore fresh = new HomeStore(db);
        fresh.load(alice);
        assertEquals(List.of("c"), fresh.names(alice));
    }

    @Test
    void homeLimitUsesTheBiggestPermission() {
        assertEquals(3, HomeStore.resolveLimit(3, false, List.of("minecord.pvp", "essentials.fly")));
        assertEquals(10, HomeStore.resolveLimit(3, false, List.of("minecord.homes.5", "minecord.homes.10", "minecord.homes.unlimitedish")));
        assertEquals(3, HomeStore.resolveLimit(3, false, List.of("minecord.homes.2")));
        assertEquals(-1, HomeStore.resolveLimit(3, true, List.of()));
    }

    // ---- warps and spawn

    @Test
    void warpsAndSpawnPersist() throws Exception {
        WarpStore warps = new WarpStore(db);
        warps.load();
        warps.set("Market", new SavedLocation("world", 10, 70, 10, 0, 0), "admin");
        warps.setIcon("market", "EMERALD");
        warps.set("pvp", new SavedLocation("world", 0, 70, 0, 0, 0), "admin");
        warps.setSpawn(new SavedLocation("world", 3, 80, 3, 180f, 0f));
        assertTrue(warps.delete("PVP"));
        flush();

        WarpStore fresh = new WarpStore(db);
        fresh.load();
        assertEquals(1, fresh.count());
        assertEquals("EMERALD", fresh.get("MARKET").icon());
        assertEquals(180f, fresh.spawn().yaw());
        assertNotNull(fresh.get("market"));
        assertNull(fresh.get("pvp"));
    }

    @Test
    void homesKeepCreationOrderAfterReload() throws Exception {
        HomeStore homes = new HomeStore(db);
        homes.load(alice);
        // Created within the same second: reload must not fall back to alphabetical order.
        homes.set(alice, "zeta", new SavedLocation("w", 1, 1, 1, 0, 0));
        homes.set(alice, "alpha", new SavedLocation("w", 2, 2, 2, 0, 0));
        homes.set(alice, "mid", new SavedLocation("w", 3, 3, 3, 0, 0));
        assertEquals(List.of("zeta", "alpha", "mid"), homes.names(alice));
        flush();
        HomeStore fresh = new HomeStore(db);
        fresh.load(alice);
        assertEquals(List.of("zeta", "alpha", "mid"), fresh.names(alice));
        // Renaming and moving keep the slot.
        assertTrue(fresh.rename(alice, "alpha", "omega"));
        fresh.set(alice, "ZETA", new SavedLocation("w", 9, 9, 9, 0, 0));
        flush();
        HomeStore again = new HomeStore(db);
        again.load(alice);
        assertEquals(List.of("zeta", "omega", "mid"), again.names(alice));
        assertEquals(9, again.get(alice, "zeta").x());
    }

    @Test
    void homeRenameCanOnlyChangeTheCase() throws Exception {
        HomeStore homes = new HomeStore(db);
        homes.load(alice);
        homes.set(alice, "base", new SavedLocation("w", 1, 2, 3, 0, 0));
        assertTrue(homes.rename(alice, "base", "Base"));
        flush();
        HomeStore fresh = new HomeStore(db);
        fresh.load(alice);
        assertEquals(List.of("Base"), fresh.names(alice));
    }

    @Test
    void aLateLoadAfterQuitLeavesNothingBehind() throws Exception {
        HomeStore homes = new HomeStore(db);
        homes.loadAsync(alice);
        homes.unload(alice); // quit before the disk read finished
        flush();
        assertFalse(homes.isLoaded(alice));
        assertTrue(homes.names(alice).isEmpty());

        homes.loadAsync(alice); // a normal join still loads
        flush();
        assertTrue(homes.isLoaded(alice));
    }

    @Test
    void settingAHomeForAPlayerThatIsNotLoadedWritesTheDiskOnly() throws Exception {
        HomeStore homes = new HomeStore(db);
        homes.set(alice, "late", new SavedLocation("w", 1, 1, 1, 0, 0));
        assertFalse(homes.isLoaded(alice));
        assertTrue(homes.names(alice).isEmpty()); // no half-filled cache posing as "all their homes"
        assertNull(homes.get(alice, "late"));
        assertFalse(homes.delete(alice, "late"));
        assertFalse(homes.rename(alice, "late", "later"));
        flush();
        HomeStore fresh = new HomeStore(db);
        fresh.load(alice);
        assertEquals(List.of("late"), fresh.names(alice));
    }

    @Test
    void movingAWarpKeepsItsNameCaseIconAndCreator() throws Exception {
        WarpStore warps = new WarpStore(db);
        warps.load();
        warps.set("Market", new SavedLocation("world", 10, 70, 10, 0, 0), "admin");
        warps.setIcon("MARKET", "EMERALD");
        warps.set("market", new SavedLocation("world_nether", 1, 2, 3, 0, 0), "someone-else");
        assertEquals(1, warps.count());
        flush();
        WarpStore fresh = new WarpStore(db);
        fresh.load();
        WarpStore.Warp w = fresh.get("MaRkEt");
        assertEquals("Market", w.name());
        assertEquals("EMERALD", w.icon());
        assertEquals("admin", w.createdBy());
        assertEquals("world_nether", w.location().world());
        assertFalse(fresh.setIcon("nope", "STONE"));
        assertFalse(fresh.delete("nope"));
    }

    @Test
    void spawnIsReplacedNotDuplicatedAndUnsetIsNull() throws Exception {
        WarpStore warps = new WarpStore(db);
        warps.load();
        assertNull(warps.spawn());
        warps.setSpawn(new SavedLocation("world", 1, 64, 1, 0, 0));
        warps.setSpawn(new SavedLocation("lobby", 5, 70, 5, 90f, 0f));
        flush();
        WarpStore fresh = new WarpStore(db);
        fresh.load();
        assertEquals("lobby", fresh.spawn().world());
        assertEquals(90f, fresh.spawn().yaw());
        assertEquals(0, fresh.count()); // the spawn is not a warp
    }

    // ---- kits and stats

    @Test
    void kitClaimsAreRememberedAndResettable() {
        KitStore kits = new KitStore(db);
        kits.recordClaim(alice, "Daily", 1_000);
        kits.recordClaim(alice, "daily", 2_000); // same kit, newer claim
        assertEquals(2_000, kits.claims(alice).get("daily"));
        assertTrue(kits.claims(bob).isEmpty());
        assertTrue(kits.resetClaim(alice, "DAILY"));
        assertTrue(kits.claims(alice).isEmpty());
    }

    @Test
    void statsAccumulate() {
        StatsStore stats = new StatsStore(db);
        stats.recordJoin(alice, 1_000);
        stats.recordJoin(alice, 2_000);
        StatsStore.Delta d = new StatsStore.Delta();
        d.playSeconds = 600;
        d.kills = 2;
        d.deaths = 1;
        d.broken = 40;
        stats.add(alice, d, 2_600);
        stats.add(alice, d, 3_200);
        StatsStore.PlayerStats s = stats.find(alice);
        assertEquals(1_000, s.firstJoin());
        assertEquals(3_200, s.lastSeen());
        assertEquals(2, s.joins());
        assertEquals(1_200, s.playtimeSeconds());
        assertEquals(4, s.kills());
        assertEquals(80, s.blocksBroken());
        assertEquals(2.0, s.kdRatio(), 0.0001);
        assertNull(stats.find(bob));
    }

    @Test
    void statsCreateARowIfCountersArriveBeforeTheJoinRecord() {
        StatsStore stats = new StatsStore(db);
        StatsStore.Delta d = new StatsStore.Delta();
        d.mobKills = 3;
        stats.add(alice, d, 500);
        assertEquals(3, stats.find(alice).mobKills());
    }
}
