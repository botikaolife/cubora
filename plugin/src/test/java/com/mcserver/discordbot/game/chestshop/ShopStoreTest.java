package com.mcserver.discordbot.game.chestshop;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.economy.EconomyStore;
import com.mcserver.discordbot.game.progress.DeliveryStore;
import com.mcserver.discordbot.game.util.Money;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ShopStoreTest {

    private static final UUID ANA = new UUID(0, 1);
    private static final UUID BOB = new UUID(0, 2);

    private Database db;
    private EconomyStore money;
    private DeliveryStore deliveries;
    private ShopStore store;
    private ShopBook.Shop shop;

    @BeforeEach
    void open() {
        db = Database.openInMemory();
        money = new EconomyStore(db);
        deliveries = new DeliveryStore(db);
        store = new ShopStore(db, money, deliveries);
        money.set(ANA, 1_000, "t", "");
        money.set(BOB, 1_000, "t", "");
        shop = store.create(new ShopBook.Shop(-1, ANA, "Ana", new ShopBook.Spot("w", 1, 2, 3), new ShopBook.Spot("w", 1, 2, 4), "item", "Diamond", 4, 300, 200), 0, 1);
    }

    @AfterEach
    void close() {
        db.close();
    }

    private int holds() {
        return db.queryOne("SELECT COUNT(*) FROM mc_shop_holds", r -> r.getInt(1));
    }

    @Test
    void aSaleMovesMoneyAndHoldsTheItemsForTheBuyer() {
        ShopStore.Trade t = store.trade(shop, BOB, "Bob", true, "stack", 8, 600, 10, 0, 5);
        assertEquals(ShopStore.Status.OK, t.status());
        assertEquals(540, t.paid());
        assertEquals(400, money.find(BOB));
        assertEquals(1_540, money.find(ANA));
        assertEquals(1, holds());
        assertEquals(1, store.recover(6), "the server stopped before Bob had them");
        assertEquals(1, deliveries.count(BOB));
        assertEquals(0, holds());
        store.deliver(t.hold(), BOB, "stack", 7);
        assertEquals(1, deliveries.count(BOB), "never twice");
    }

    @Test
    void whatIsRefusedGoesBackWhereItCameFrom() {
        ShopStore.Trade poor = store.trade(shop, BOB, "Bob", true, "stack", 8, 5_000, 0, 0, 5);
        assertEquals(ShopStore.Status.CUSTOMER_POOR, poor.status());
        assertEquals(1_000, money.find(BOB));
        store.deliver(poor.hold(), ANA, "stack", 6);
        ShopStore.Trade owner = store.trade(shop, BOB, "Bob", false, "stack", 8, 5_000, 0, 0, 5);
        assertEquals(ShopStore.Status.OWNER_POOR, owner.status());
        money.set(ANA, Money.MAX_CENTS, "t", "");
        assertEquals(ShopStore.Status.FULL, store.trade(shop, BOB, "Bob", true, "stack", 8, 100, 0, 0, 5).status());
        assertEquals(1_000, money.find(BOB), "taken money came back with the rest");
        assertEquals(2, holds());
        store.recover(7);
        assertEquals(1, deliveries.count(BOB));
        assertEquals(2, deliveries.count(ANA));
        assertEquals(0, store.sales(ANA, 10).size());
    }

    @Test
    void theOwnerHearsOnceWhatHappened() {
        store.trade(shop, BOB, "Bob", true, "stack", 4, 300, 0, 0, 5);
        store.trade(shop, BOB, "Bob", true, "stack", 4, 300, 0, 0, 6);
        store.trade(shop, BOB, "Bob", false, "stack", 4, 200, 0, 0, 7);
        assertEquals(new ShopStore.Away(2, 600, 1, 200), store.away(ANA));
        assertEquals(new ShopStore.Away(0, 0, 0, 0), store.away(ANA));
        assertEquals("Bob", store.sales(ANA, 1).get(0).other());
        store.prune(7);
        assertEquals(1, store.sales(ANA, 10).size());
    }

    @Test
    void shopsAreStoredChangedAndPaidFor() {
        assertNull(store.create(shop, 5_000, 1), "too expensive");
        store.prices(shop.id(), 0, 150);
        store.rename(ANA, "Anna");
        ShopBook.Shop read = store.load().get(0);
        assertEquals(150, read.buy());
        assertEquals("Anna", read.ownerName());
        ShopBook book = new ShopBook();
        book.put(read);
        assertEquals(read, book.at(new ShopBook.Spot("w", 1, 2, 4)));
        assertEquals(read, book.at(new ShopBook.Spot("w", 1, 2, 3)));
        book.remove(read.id());
        assertNull(book.at(new ShopBook.Spot("w", 1, 2, 3)));
        store.delete(read.id());
        assertEquals(0, store.load().size());
    }

    @Test
    void pricesThatGiveMoneyAwayAreRefused() {
        assertNull(ShopBook.problem(100, 100));
        assertNull(ShopBook.problem(0, 100));
        assertNotNull(ShopBook.problem(100, 101));
        assertNotNull(ShopBook.problem(0, 0));
        assertEquals(2, ShopBook.lots(11, 4, 16));
        assertEquals(1, ShopBook.lots(11, 4, 1));
        assertEquals(0, ShopBook.lots(3, 4, 16));
    }
}
