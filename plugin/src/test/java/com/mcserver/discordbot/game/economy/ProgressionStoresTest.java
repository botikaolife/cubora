package com.mcserver.discordbot.game.economy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.banknote.BanknoteStore;
import com.mcserver.discordbot.game.bounty.BountyStore;
import com.mcserver.discordbot.game.rewards.DailyRules;
import com.mcserver.discordbot.game.rewards.DailyStore;
import com.mcserver.discordbot.game.shop.ShopCatalog;
import com.mcserver.discordbot.game.util.Money;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** MAJOR-I: daily rewards, banknotes, bounties and shop pricing, through the v11 tables and the ledger. */
class ProgressionStoresTest {

    private Database db;
    private EconomyStore eco;
    private final UUID alex = UUID.randomUUID();
    private final UUID bob = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        db = Database.openInMemory();
        eco = new EconomyStore(db);
        eco.ensureAccount(alex, 10_000);
        eco.ensureAccount(bob, 0);
    }

    @AfterEach
    void tearDown() {
        db.close();
    }

    private long balance(UUID id) {
        return eco.find(id);
    }

    // ---- daily rewards

    @Test
    void streakRules() {
        assertEquals(1, DailyRules.nextStreak(-1, 0, 100));
        assertEquals(0, DailyRules.nextStreak(100, 3, 100));
        assertEquals(4, DailyRules.nextStreak(99, 3, 100));
        assertEquals(1, DailyRules.nextStreak(97, 3, 100));
        assertEquals(500, DailyRules.payout(500, 100, 1, 7));
        assertEquals(800, DailyRules.payout(500, 100, 4, 7));
        assertEquals(1200, DailyRules.payout(500, 100, 30, 7));
        assertEquals(500, DailyRules.payout(500, 100, 30, 0));
        assertEquals(3, DailyRules.currentStreak(99, 3, 100));
        assertEquals(0, DailyRules.currentStreak(90, 3, 100));
    }

    @Test
    void dailyPaysOncePerDayAndBuildsAStreak() {
        DailyStore daily = new DailyStore(db, eco);
        DailyStore.Claim first = daily.claim(bob, 100, 5000, 1000, 7, 1);
        assertEquals(DailyStore.Status.OK, first.status());
        assertEquals(5000, balance(bob));
        assertEquals(DailyStore.Status.ALREADY_CLAIMED, daily.claim(bob, 100, 5000, 1000, 7, 2).status());
        assertEquals(5000, balance(bob));
        DailyStore.Claim second = daily.claim(bob, 101, 5000, 1000, 7, 3);
        assertEquals(2, second.streak());
        assertEquals(6000, second.amount());
        assertEquals(11_000, balance(bob));
        assertEquals(1, daily.claim(bob, 105, 5000, 1000, 7, 4).streak());
        assertEquals(1, daily.topStreaks(105, 10).size());
        assertEquals("DAILY", eco.history(bob, 1, 0).get(0).type());
    }

    @Test
    void dailyLeavesNoClaimWhenTheBalanceIsFull() {
        DailyStore daily = new DailyStore(db, eco);
        eco.set(bob, Money.MAX_CENTS, "test", "");
        assertEquals(DailyStore.Status.RECEIVER_FULL, daily.claim(bob, 100, 5000, 0, 0, 1).status());
        assertEquals(-1, daily.last(bob).day());
    }

    // ---- banknotes

    @Test
    void banknoteCashesExactlyOnce() {
        BanknoteStore notes = new BanknoteStore(db, eco);
        assertEquals(BanknoteStore.Status.INSUFFICIENT_FUNDS, notes.issue("n0", alex, 1_000_000, 1).status());
        assertEquals(BanknoteStore.Status.OK, notes.issue("n1", alex, 2500, 1).status());
        assertEquals(7500, balance(alex));
        assertEquals(2500, notes.outstanding()[1]);
        assertEquals(BanknoteStore.Status.OK, notes.redeem("n1", bob, 2).status());
        assertEquals(2500, balance(bob));
        assertEquals(BanknoteStore.Status.ALREADY_REDEEMED, notes.redeem("n1", bob, 3).status());
        assertEquals(BanknoteStore.Status.UNKNOWN, notes.redeem("forged", bob, 3).status());
        assertEquals(2500, balance(bob));
        assertEquals(0, notes.outstanding()[0]);
    }

    @Test
    void banknoteStaysValidWhenTheRedeemerIsFull() {
        BanknoteStore notes = new BanknoteStore(db, eco);
        notes.issue("n1", alex, 100, 1);
        eco.set(bob, Money.MAX_CENTS, "test", "");
        assertEquals(BanknoteStore.Status.RECEIVER_FULL, notes.redeem("n1", bob, 2).status());
        assertEquals(BanknoteStore.Status.OK, notes.redeem("n1", alex, 3).status());
    }

    // ---- bounties

    @Test
    void bountyIsEscrowedThenClaimedOnce() {
        BountyStore bounties = new BountyStore(db, eco);
        UUID carl = UUID.randomUUID();
        assertEquals(BountyStore.Status.OK, bounties.place(alex, "Alex", carl, "Carl", 3000, 1).status());
        assertEquals(BountyStore.Status.OK, bounties.place(alex, "Alex", carl, "Carl", 1000, 2).status());
        assertEquals(6000, balance(alex));
        assertEquals(4000, bounties.total(carl).amount());
        assertEquals(1, bounties.top(10).size());
        assertEquals(BountyStore.Status.NONE, bounties.claim(carl, carl, 3).status());
        BountyStore.Result claim = bounties.claim(carl, bob, 3);
        assertEquals(BountyStore.Status.OK, claim.status());
        assertEquals(2, claim.count());
        assertEquals(4000, balance(bob));
        assertEquals(BountyStore.Status.NONE, bounties.claim(carl, bob, 4).status());
        assertEquals(4000, balance(bob));
    }

    @Test
    void bountyCancelRefundsOnlyYourOwn() {
        BountyStore bounties = new BountyStore(db, eco);
        UUID carl = UUID.randomUUID();
        eco.deposit(bob, 500, "TEST", "test", "");
        bounties.place(alex, "Alex", carl, "Carl", 3000, 1);
        bounties.place(bob, "Bob", carl, "Carl", 500, 1);
        assertEquals(BountyStore.Status.OK, bounties.cancel(alex, carl, 2).status());
        assertEquals(10_000, balance(alex));
        assertEquals(BountyStore.Status.NONE, bounties.cancel(alex, carl, 3).status());
        assertEquals(500, bounties.total(carl).amount());
        assertEquals(BountyStore.Status.INSUFFICIENT_FUNDS, bounties.place(bob, "Bob", carl, "Carl", 1, 4).status());
    }

    // ---- shop

    @Test
    void shopCatalogRefusesBadAndMoneyPrintingLines() {
        Set<String> real = Set.of("DIAMOND", "COAL", "BREAD");
        ShopCatalog.Parsed parsed = ShopCatalog.parse(List.of("DIAMOND 200 80", "coal 0 2", "BREAD 5 -", "DIAMOND 1 1",
                "STONE 1 1", "COAL 1 5", "BREAD x 1", "BREAD 0 0", "just words"), real::contains);
        assertEquals(List.of(new ShopCatalog.Item("DIAMOND", 20_000, 8_000), new ShopCatalog.Item("COAL", 0, 200),
                new ShopCatalog.Item("BREAD", 500, 0)), parsed.items());
        assertEquals(6, parsed.errors().size());
        assertTrue(parsed.errors().stream().anyMatch(e -> e.contains("above the buy price")));
    }

    @Test
    void shopTotalsAndTax() {
        assertEquals(6400, ShopCatalog.total(100, 64));
        assertEquals(-1, ShopCatalog.total(Money.MAX_CENTS, 2));
        assertEquals(0, ShopCatalog.tax(1000, 0));
        assertEquals(99, ShopCatalog.tax(999, 10));
        assertEquals(1000, ShopCatalog.tax(1000, 150));
    }
}
