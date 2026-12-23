package com.mcserver.discordbot.game.economy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.auction.AuctionRules;
import com.mcserver.discordbot.game.auction.AuctionStore;
import com.mcserver.discordbot.game.bank.BankRules;
import com.mcserver.discordbot.game.bank.BankStore;
import com.mcserver.discordbot.game.crates.CrateCatalog;
import com.mcserver.discordbot.game.jobs.JobCatalog;
import com.mcserver.discordbot.game.jobs.JobStore;
import com.mcserver.discordbot.game.progress.Achievements;
import com.mcserver.discordbot.game.progress.Counters;
import com.mcserver.discordbot.game.progress.DeliveryStore;
import com.mcserver.discordbot.game.progress.Progression;
import com.mcserver.discordbot.game.progress.RewardSpec;
import com.mcserver.discordbot.game.progress.SeasonTiers;
import com.mcserver.discordbot.game.quests.QuestCatalog;
import com.mcserver.discordbot.game.quests.QuestStore;
import com.mcserver.discordbot.game.util.Money;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** MAJOR-I: bank, auctions, deliveries, jobs, quests, achievements, seasons and crates, through the v12 tables. */
class EconomyMajorTest {

    private Database db;
    private EconomyStore eco;
    private DeliveryStore deliveries;
    private final UUID alex = UUID.randomUUID();
    private final UUID bob = UUID.randomUUID();
    private final UUID carl = UUID.randomUUID();
    private static final Set<String> ITEMS = Set.of("DIAMOND", "IRON_INGOT");

    @BeforeEach
    void setUp() {
        db = Database.openInMemory();
        eco = new EconomyStore(db);
        deliveries = new DeliveryStore(db);
        eco.ensureAccount(alex, 100_000);
        eco.ensureAccount(bob, 100_000);
        eco.ensureAccount(carl, 100_000);
    }

    @AfterEach
    void tearDown() {
        db.close();
    }

    private long wallet(UUID id) {
        return eco.find(id);
    }

    // ---- bank

    @Test
    void interestIsDailyCappedAndLimitedToThirtyDays() {
        assertEquals(0, BankRules.interest(10_000, 5, 5, 100, 1_000_000, Money.MAX_CENTS));
        assertEquals(100, BankRules.interest(10_000, 5, 6, 100, 1_000_000, Money.MAX_CENTS));
        assertEquals(201, BankRules.interest(10_000, 5, 7, 100, 1_000_000, Money.MAX_CENTS)); // compounded
        assertEquals(50, BankRules.interest(1_000_000, 5, 6, 100, 5_000, Money.MAX_CENTS)); // only the capped part earns
        assertEquals(BankRules.interest(10_000, 0, 30, 100, 1_000_000, Money.MAX_CENTS),
                BankRules.interest(10_000, 0, 400, 100, 1_000_000, Money.MAX_CENTS));
        assertEquals(0, BankRules.interest(10_000, 5, 9, 0, 1_000_000, Money.MAX_CENTS));
    }

    @Test
    void bankMovesMoneyBothWaysAndPaysInterestOnce() {
        BankStore bank = new BankStore(db, eco);
        BankStore.Rates rates = new BankStore.Rates(100, 1_000_000_000, Money.MAX_CENTS);
        assertTrue(bank.deposit(alex, 50_000, 10, rates).ok());
        assertEquals(50_000, wallet(alex));
        assertEquals(BankStore.Status.INSUFFICIENT_FUNDS, bank.deposit(alex, 60_000, 10, rates).status());
        BankStore.Result later = bank.balance(alex, 11, rates);
        assertEquals(500, later.interest());
        assertEquals(50_500, later.bank());
        assertEquals(0, bank.balance(alex, 11, rates).interest());
        assertEquals(BankStore.Status.INSUFFICIENT_FUNDS, bank.withdraw(alex, 60_000, 11, rates).status());
        assertTrue(bank.withdraw(alex, 50_500, 11, rates).ok());
        assertEquals(100_500, wallet(alex));
        // An account emptied to 0 is not listed among the savers.
        assertTrue(bank.top(5).isEmpty());
    }

    // ---- auctions

    @Test
    void auctionRules() {
        assertEquals(1000, AuctionRules.minimumBid(1000, null, 5));
        assertEquals(1050, AuctionRules.minimumBid(1000, 1000L, 5));
        assertEquals(11, AuctionRules.minimumBid(1000, 10L, 5)); // at least one cent more
        assertEquals(160, AuctionRules.extendedExpiry(130, 100, 60));
        assertEquals(500, AuctionRules.extendedExpiry(500, 100, 60));
        assertEquals(950, AuctionRules.sellerGets(1000, 5));
    }

    @Test
    void fixedPriceSaleMovesMoneyAndDeliversOnce() {
        AuctionStore ah = new AuctionStore(db, eco, deliveries);
        AuctionStore.Result listed = ah.list(alex, "Alex", "item-data", "1x Diamond", false, 10_000, 500, 5, 0, 1000);
        assertTrue(listed.ok());
        assertEquals(99_500, wallet(alex));
        long id = listed.amount();
        assertEquals(AuctionStore.Status.OWN_LISTING, ah.buy(id, alex, 5, 10).status());
        assertTrue(ah.buy(id, bob, 5, 10).ok());
        assertEquals(90_000, wallet(bob));
        assertEquals(99_500 + 9_500, wallet(alex));
        assertEquals(AuctionStore.Status.NOT_ACTIVE, ah.buy(id, carl, 5, 11).status());
        assertEquals(100_000, wallet(carl));
        List<DeliveryStore.Row> got = deliveries.take(bob, 10);
        assertEquals(1, got.size());
        assertEquals("item-data", got.get(0).item());
        assertTrue(deliveries.take(bob, 10).isEmpty());
    }

    @Test
    void biddingRefundsTheOutbidAndSettlesToTheWinner() {
        AuctionStore ah = new AuctionStore(db, eco, deliveries);
        long id = ah.list(alex, "Alex", "sword", "1x Sword", true, 1_000, 0, 5, 0, 1000).amount();
        assertEquals(AuctionStore.Status.TOO_LOW, ah.bid(id, bob, "Bob", 999, 5, 10, 60).status());
        assertTrue(ah.bid(id, bob, "Bob", 1_000, 5, 10, 60).ok());
        assertEquals(99_000, wallet(bob));
        assertEquals(AuctionStore.Status.TOO_LOW, ah.bid(id, carl, "Carl", 1_040, 5, 11, 60).status());
        assertTrue(ah.bid(id, carl, "Carl", 2_000, 5, 11, 60).ok());
        assertEquals(100_000, wallet(bob)); // refunded
        assertEquals(98_000, wallet(carl));
        assertEquals(AuctionStore.Status.HAS_BIDS, ah.cancel(id, alex, false, 12).status());
        assertTrue(ah.settle(999, 10).isEmpty());
        List<AuctionStore.Settled> done = ah.settle(1000, 10);
        assertEquals(1, done.size());
        assertEquals(carl, done.get(0).winner());
        assertEquals(101_800, wallet(alex));
        assertEquals("sword", deliveries.take(carl, 5).get(0).item());
        assertTrue(ah.settle(2000, 10).isEmpty());
    }

    @Test
    void unsoldAndCancelledListingsGoBackToTheSeller() {
        AuctionStore ah = new AuctionStore(db, eco, deliveries);
        long a = ah.list(alex, "Alex", "a", "a", false, 100, 0, 5, 0, 50).amount();
        long b = ah.list(alex, "Alex", "b", "b", false, 100, 0, 5, 0, 500).amount();
        assertEquals(AuctionStore.Status.LIMIT, ah.list(alex, "Alex", "c", "c", false, 100, 0, 2, 0, 500).status());
        assertTrue(ah.cancel(b, alex, false, 10).ok());
        assertEquals(AuctionStore.Status.NOT_FOUND, ah.cancel(a, bob, false, 10).status());
        assertEquals(1, ah.settle(60, 0).size());
        assertEquals(2, deliveries.take(alex, 10).size());
    }

    // ---- jobs and quests

    @Test
    void jobCatalogMatchesWildcardsAndLevelsRaisePay() {
        JobCatalog.Parsed parsed = JobCatalog.parse(List.of("miner BREAK *_ORE 1 5", "miner BREAK STONE 0.05 1", "fisher FISH ANY 2 8",
                "bad line", "x DANCE STONE 1 1"));
        assertEquals(2, parsed.errors().size());
        assertNotNull(JobCatalog.match(parsed.jobs().get("miner"), JobCatalog.Action.BREAK, "DEEPSLATE_IRON_ORE"));
        assertNull(JobCatalog.match(parsed.jobs().get("miner"), JobCatalog.Action.BREAK, "DIRT"));
        assertNotNull(JobCatalog.match(parsed.jobs().get("fisher"), JobCatalog.Action.FISH, "COD"));
        assertEquals(1, JobCatalog.level(99));
        assertEquals(2, JobCatalog.level(100));
        assertEquals(3, JobCatalog.level(400));
        assertEquals(400, JobCatalog.xpFor(3));
        assertEquals(100, JobCatalog.pay(100, 1, 2, 50));
        assertEquals(118, JobCatalog.pay(100, 10, 2, 50));
        assertEquals(118, JobCatalog.pay(100, 99, 2, 10));
    }

    @Test
    void jobStoreLimitsJobsAndTracksXp() {
        JobStore jobs = new JobStore(db);
        assertEquals(JobStore.Status.OK, jobs.join(alex, "miner", 1, 0));
        assertEquals(JobStore.Status.ALREADY, jobs.join(alex, "miner", 1, 0));
        assertEquals(JobStore.Status.LIMIT, jobs.join(alex, "fisher", 1, 0));
        assertEquals(150, jobs.addXp(alex, "miner", 150)[1]);
        assertNull(jobs.addXp(alex, "fisher", 10));
        assertEquals(1, jobs.top("miner", 5).size());
        assertEquals(JobStore.Status.OK, jobs.leave(alex, "miner"));
        assertEquals(JobStore.Status.NOT_IN_JOB, jobs.leave(alex, "miner"));
    }

    @Test
    void questsAreStablePerDayAndPayOnce() {
        QuestCatalog.Parsed parsed = QuestCatalog.parse(List.of("a BREAK STONE 10 5 20", "b KILL ZOMBIE 3 5 20", "c FISH ANY 2 0 10",
                "d BREAK DIRT 1 1 1", "a BREAK DIRT 1 1 1", "nope"));
        assertEquals(4, parsed.quests().size());
        assertEquals(2, parsed.errors().size());
        List<QuestCatalog.Quest> today = QuestCatalog.assign(parsed.quests(), alex, 100, 3);
        assertEquals(3, today.size());
        assertEquals(today, QuestCatalog.assign(parsed.quests(), alex, 100, 3));
        assertEquals(4, QuestCatalog.assign(parsed.quests(), alex, 100, 9).size());

        QuestStore store = new QuestStore(db, eco);
        QuestCatalog.Quest stone = parsed.quests().get(0);
        assertFalse(store.advance(bob, 100, stone, 6, 1));
        assertTrue(store.advance(bob, 100, stone, 6, 2));
        assertFalse(store.advance(bob, 100, stone, 6, 3));
        assertEquals(100_500, wallet(bob));
        assertEquals(10, store.progress(bob, 100).get("a").progress());
        assertTrue(store.progress(bob, 100).get("a").completed());
        assertEquals("Break 10 stone", stone.describe());
    }

    // ---- progression, seasons, crates

    @Test
    void rewardSpecsParseAndDescribe() {
        assertEquals(new RewardSpec(RewardSpec.Type.MONEY, "", 5_000), RewardSpec.parse("MONEY 50".split(" "), 0, ITEMS::contains));
        assertEquals(new RewardSpec(RewardSpec.Type.ITEM, "DIAMOND", 2), RewardSpec.parse("item diamond 2".split(" "), 0, ITEMS::contains));
        assertEquals(new RewardSpec(RewardSpec.Type.KEY, "rare", 1), RewardSpec.parse("KEY Rare 1".split(" "), 0, ITEMS::contains));
        assertNull(RewardSpec.parse("ITEM STONE 2".split(" "), 0, ITEMS::contains));
        assertNull(RewardSpec.parse("MONEY".split(" "), 0, ITEMS::contains));
        assertEquals("2 Diamond", RewardSpec.parse("ITEM DIAMOND 2".split(" "), 0, ITEMS::contains).describe("$"));
    }

    @Test
    void seasonTiersSortAndCount() {
        SeasonTiers.Parsed p = SeasonTiers.parse(List.of("500 MONEY 10", "100 KEY common 1", "100 MONEY 1", "300 XP 5", "x"), ITEMS::contains);
        assertEquals(List.of(100L, 500L), p.tiers().stream().map(SeasonTiers.Tier::xp).toList());
        assertEquals(1, p.tiers().get(0).number());
        assertEquals(3, p.errors().size());
        assertEquals(1, SeasonTiers.reached(p.tiers(), 499));
    }

    @Test
    void cratesShowOddsAndPickByWeight() {
        CrateCatalog.Parsed p = CrateCatalog.parse(List.of("common 75 MONEY 10", "common 25 ITEM DIAMOND 1", "rare 1 KEY common 2", "bad"), ITEMS::contains);
        List<CrateCatalog.Entry> common = p.crates().get("common");
        assertEquals(75.0, CrateCatalog.percent(common, common.get(0)));
        assertEquals(25.0, CrateCatalog.percent(common, common.get(1)));
        assertEquals(common.get(0), CrateCatalog.pick(common, bound -> 74));
        assertEquals(common.get(1), CrateCatalog.pick(common, bound -> 75));
        assertEquals(1, p.errors().size());
    }

    @Test
    void progressionGrantsKeysItemsAndMoneyAndClaimsTiersOnce() {
        Progression progression = new Progression(null, db, null, eco, deliveries, () -> "$");
        db.transaction(() -> {
            progression.grantWithin(alex, new RewardSpec(RewardSpec.Type.KEY, "rare", 2), "test", 1);
            progression.grantWithin(alex, new RewardSpec(RewardSpec.Type.ITEM, "DIAMOND", 70), "test", 1);
            progression.grantWithin(alex, new RewardSpec(RewardSpec.Type.MONEY, "", 500), "test", 1);
        });
        assertEquals(2, progression.keys(alex, "rare"));
        assertEquals(100_500, wallet(alex));
        assertEquals("plain:DIAMOND:70", deliveries.take(alex, 5).get(0).item());
        db.transaction(() -> assertTrue(progression.useKeyWithin(alex, "rare")));
        db.transaction(() -> assertTrue(progression.useKeyWithin(alex, "rare")));
        db.transaction(() -> assertFalse(progression.useKeyWithin(alex, "rare")));

        progression.add(bob, Counters.QUESTS, 3);
        progression.best(bob, Counters.JOB_LEVEL, 5);
        progression.best(bob, Counters.JOB_LEVEL, 2);
        assertEquals(3, progression.counter(bob, Counters.QUESTS));
        assertEquals(5, progression.counter(bob, Counters.JOB_LEVEL));
        assertTrue(progression.unlocked(bob).isEmpty()); // achievements module off (no settings): counted, not unlocked

        db.update("INSERT INTO mc_season_xp(season, uuid, xp) VALUES ('s1', ?, 250)", carl.toString());
        List<SeasonTiers.Tier> tiers = SeasonTiers.parse(List.of("100 MONEY 1", "200 KEY common 1", "300 MONEY 5"), ITEMS::contains).tiers();
        assertEquals(2, progression.claimTiers("s1", carl, tiers).size());
        assertTrue(progression.claimTiers("s1", carl, tiers).isEmpty());
        assertEquals(100_100, wallet(carl));
        assertEquals(Set.of(1, 2), progression.claimedTiers("s1", carl));
    }

    @Test
    void achievementRewardsScale() {
        Achievements.Achievement first = Achievements.find("first_daily");
        assertEquals(5_000, Achievements.reward(first, 100));
        assertEquals(0, Achievements.reward(first, 0));
        assertEquals(1, Achievements.reached(Counters.DAILY_STREAK, 7).size());
        assertEquals(2, Achievements.reached(Counters.DAILY_STREAK, 30).size());
    }
}
