package com.mcserver.discordbot.game.trade;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.economy.EconomyStore;
import com.mcserver.discordbot.game.util.Money;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TradeLogicTest {

    /** A fake item: kind + amount + stack limit. Mutable on purpose, like a real ItemStack. */
    static final class Stack {
        final String kind;
        int amount;
        final int max;

        Stack(String kind, int amount, int max) {
            this.kind = kind;
            this.amount = amount;
            this.max = max;
        }
    }

    private static final OfferOps.Stacks<Stack> STACKS = new OfferOps.Stacks<>() {
        public boolean similar(Stack a, Stack b) { return a.kind.equals(b.kind); }
        public int amount(Stack s) { return s.amount; }
        public void setAmount(Stack s, int amount) { s.amount = amount; }
        public int maxSize(Stack s) { return s.max; }
        public Stack copy(Stack s) { return new Stack(s.kind, s.amount, s.max); }
    };

    private final OfferOps<Stack> ops = new OfferOps<>(STACKS);

    private static Stack dirt(int n) { return new Stack("dirt", n, 64); }
    private static Stack sword(int n) { return new Stack("sword", n, 1); }

    private static Stack[] offer() { return new Stack[20]; }

    // ---- single clicks

    @Test
    void leftClickPlacesTheWholeCursorIntoAnEmptySlot() {
        Stack[] offer = offer();
        Stack cursor = dirt(10);
        OfferOps.Result<Stack> r = ops.click(offer, 3, cursor, false);
        assertTrue(r.changed());
        assertNull(r.cursor());
        assertEquals(10, offer[3].amount);
        assertNotSame(cursor, offer[3]); // no shared reference with the caller's stack
    }

    @Test
    void rightClickPlacesOneAndKeepsTheRest() {
        Stack[] offer = offer();
        OfferOps.Result<Stack> r = ops.click(offer, 0, dirt(10), true);
        assertEquals(1, offer[0].amount);
        assertEquals(9, r.cursor().amount);
        r = ops.click(offer, 1, dirt(1), true);
        assertNull(r.cursor());
    }

    @Test
    void pickingUpTakesTheWholeStackOrHalfRoundedUp() {
        Stack[] offer = offer();
        offer[0] = dirt(7);
        OfferOps.Result<Stack> half = ops.click(offer, 0, null, true);
        assertEquals(4, half.cursor().amount);
        assertEquals(3, offer[0].amount);
        OfferOps.Result<Stack> all = ops.click(offer, 0, null, false);
        assertEquals(3, all.cursor().amount);
        assertNull(offer[0]);
        offer[1] = dirt(1);
        assertEquals(1, ops.click(offer, 1, null, true).cursor().amount); // a single item is taken whole
        assertNull(offer[1]);
    }

    @Test
    void mergingNeverExceedsTheStackLimit() {
        Stack[] offer = offer();
        offer[0] = dirt(60);
        OfferOps.Result<Stack> r = ops.click(offer, 0, dirt(10), false);
        assertEquals(64, offer[0].amount);
        assertEquals(6, r.cursor().amount);
        OfferOps.Result<Stack> full = ops.click(offer, 0, dirt(5), false);
        assertFalse(full.changed());
        assertEquals(64, offer[0].amount);
        assertFalse(ops.click(offer, 0, dirt(5), true).changed()); // right click on a full stack changes nothing too
        assertEquals(64, offer[0].amount);
    }

    @Test
    void differentItemsSwap() {
        Stack[] offer = offer();
        offer[2] = dirt(5);
        OfferOps.Result<Stack> r = ops.click(offer, 2, sword(1), false);
        assertEquals("dirt", r.cursor().kind);
        assertEquals(5, r.cursor().amount);
        assertEquals("sword", offer[2].kind);
    }

    @Test
    void emptyClickOnEmptySlotChangesNothing() {
        Stack[] offer = offer();
        assertFalse(ops.click(offer, 0, null, false).changed());
        assertFalse(ops.click(offer, 0, dirt(0), true).changed()); // a zero-amount cursor counts as empty
    }

    // ---- shift click

    @Test
    void shiftInMergesFirstThenUsesEmptySlotsAndReturnsTheRemainder() {
        Stack[] offer = offer();
        offer[5] = dirt(60);
        Stack moving = dirt(70);
        Stack rest = ops.shiftIn(offer, moving);
        assertNull(rest);
        assertEquals(64, offer[5].amount);   // 4 merged into the existing stack
        assertEquals(64, offer[0].amount);   // the other 66 never overfill a slot: 64 here ...
        assertEquals(2, offer[1].amount);    // ... and 2 in the next one
        assertEquals(70, moving.amount);     // the caller's stack is untouched
    }

    @Test
    void shiftInReportsWhatDidNotFitAndLeavesTheArgumentAlone() {
        Stack[] offer = offer();
        for (int i = 0; i < offer.length; i++) offer[i] = sword(1);
        Stack moving = sword(1);
        Stack rest = ops.shiftIn(offer, moving);
        assertEquals(1, rest.amount);
        assertEquals(1, moving.amount);
        assertNotSame(moving, rest);
    }

    @Test
    void shiftOutReturnsTheStackAndEmptiesTheSlot() {
        Stack[] offer = offer();
        Stack s = dirt(9);
        offer[4] = s;
        assertSame(s, ops.shiftOut(offer, 4));
        assertNull(offer[4]);
        assertNull(ops.shiftOut(offer, 4));
    }

    // ---- conservation: no sequence of clicks may create or destroy an item

    @Test
    void randomClickSequencesNeverCreateOrDestroyItems() {
        for (long seed = 1; seed <= 25; seed++) {
            Random rnd = new Random(seed);
            Stack[] offer = offer();
            Stack[] inventory = new Stack[36];
            Stack cursor = null;
            AtomicInteger floor = new AtomicInteger(); // items that did not fit back and were "dropped"
            String[] kinds = {"dirt", "sword", "gold"};
            for (int i = 0; i < inventory.length; i++) {
                if (rnd.nextInt(3) == 0) continue;
                String k = kinds[rnd.nextInt(kinds.length)];
                inventory[i] = new Stack(k, k.equals("sword") ? 1 : 1 + rnd.nextInt(64), k.equals("sword") ? 1 : 64);
            }
            Map<String, Integer> expected = totals(offer, inventory, cursor);

            for (int step = 0; step < 4_000; step++) {
                switch (rnd.nextInt(6)) {
                    case 0, 1 -> { // plain click on an offer slot
                        OfferOps.Result<Stack> r = ops.click(offer, rnd.nextInt(offer.length), cursor, rnd.nextBoolean());
                        cursor = r.cursor();
                    }
                    case 2 -> { // pick a stack from the inventory onto an empty cursor
                        int i = rnd.nextInt(inventory.length);
                        if (cursor == null && inventory[i] != null) {
                            cursor = inventory[i];
                            inventory[i] = null;
                        }
                    }
                    case 3 -> { // put the cursor back into an empty inventory slot
                        int i = rnd.nextInt(inventory.length);
                        if (cursor != null && inventory[i] == null) {
                            inventory[i] = cursor;
                            cursor = null;
                        }
                    }
                    case 4 -> { // shift-click from the inventory into the offer, like TradeManager does
                        int i = rnd.nextInt(inventory.length);
                        if (inventory[i] != null) {
                            Stack rest = ops.shiftIn(offer, inventory[i]);
                            inventory[i] = rest; // what did not fit stays where it was
                        }
                    }
                    default -> { // shift-click an offer slot back to the inventory, overflow dropped
                        int i = rnd.nextInt(offer.length);
                        Stack out = ops.shiftOut(offer, i);
                        if (out != null) {
                            Stack left = out;
                            for (int j = 0; j < inventory.length && left != null; j++) {
                                if (inventory[j] == null) {
                                    inventory[j] = left;
                                    left = null;
                                }
                            }
                            if (left != null) floor.addAndGet(left.amount);
                        }
                    }
                }
                assertValid(offer, inventory, cursor);
                Map<String, Integer> now = totals(offer, inventory, cursor);
                for (Map.Entry<String, Integer> e : expected.entrySet()) {
                    int have = now.getOrDefault(e.getKey(), 0);
                    assertTrue(have <= e.getValue(), "seed " + seed + " step " + step + ": " + e.getKey() + " grew from " + e.getValue() + " to " + have);
                }
                assertEquals(sum(expected) - floor.get(), sum(now), "seed " + seed + " step " + step + ": total changed");
            }
        }
    }

    private static void assertValid(Stack[] offer, Stack[] inventory, Stack cursor) {
        for (Stack s : offer) if (s != null) assertTrue(s.amount >= 1 && s.amount <= s.max, "bad offer stack " + s.kind + " x" + s.amount);
        for (Stack s : inventory) if (s != null) assertTrue(s.amount >= 1 && s.amount <= s.max, "bad inventory stack " + s.kind + " x" + s.amount);
        if (cursor != null) assertTrue(cursor.amount >= 1, "bad cursor");
        // no stack object may sit in two places
        java.util.IdentityHashMap<Stack, Boolean> seen = new java.util.IdentityHashMap<>();
        for (Stack[] arr : new Stack[][] {offer, inventory}) {
            for (Stack s : arr) if (s != null) assertNull(seen.put(s, true), "a stack object is referenced twice");
        }
        if (cursor != null) assertNull(seen.put(cursor, true), "cursor shares a stack object with offer/inventory");
    }

    private static Map<String, Integer> totals(Stack[] offer, Stack[] inventory, Stack cursor) {
        Map<String, Integer> out = new TreeMap<>();
        for (Stack s : offer) if (s != null) out.merge(s.kind, s.amount, Integer::sum);
        for (Stack s : inventory) if (s != null) out.merge(s.kind, s.amount, Integer::sum);
        if (cursor != null) out.merge(cursor.kind, cursor.amount, Integer::sum);
        return out;
    }

    private static int sum(Map<String, Integer> m) {
        return m.values().stream().mapToInt(Integer::intValue).sum();
    }

    // ---- money steps

    @Test
    void moneyStepsAndClamping() {
        assertEquals(100, TradeMoney.step(false, false));
        assertEquals(1_000, TradeMoney.step(true, false));
        assertEquals(10_000, TradeMoney.step(false, true));
        assertEquals(100_000, TradeMoney.step(true, true));
        assertEquals(0, TradeMoney.adjust(50, -100, 10_000));
        assertEquals(500, TradeMoney.adjust(400, 100, 500));
        assertEquals(500, TradeMoney.adjust(500, 100, 500)); // capped at the balance
        assertEquals(0, TradeMoney.adjust(300, 100, -5));    // a negative cap behaves as 0
        assertEquals(Money.MAX_CENTS, TradeMoney.adjust(Money.MAX_CENTS - 1, 100_000, Long.MAX_VALUE));
    }

    // ---- escrow rows and the money swap share one transaction

    private Database db;
    private TradeEscrowStore escrow;
    private EconomyStore eco;
    private final UUID alice = UUID.randomUUID();
    private final UUID bob = UUID.randomUUID();

    @BeforeEach
    void open() {
        db = Database.openInMemory();
        escrow = new TradeEscrowStore(db);
        eco = new EconomyStore(db);
        eco.ensureAccount(alice, 1_000);
        eco.ensureAccount(bob, 300);
    }

    @AfterEach
    void close() {
        db.close();
    }

    private Map<String, String> owed(String forAlice, String forBob) {
        Map<String, String> rows = new LinkedHashMap<>();
        rows.put(alice.toString(), forAlice);
        rows.put(bob.toString(), forBob);
        return rows;
    }

    @Test
    void escrowStoreRoundTrip() {
        escrow.put("u", "a", 1);
        assertEquals("a", escrow.get("u"));
        escrow.put("u", "b", 2);
        assertEquals("b", escrow.get("u"));
        escrow.delete("u");
        assertNull(escrow.get("u"));
    }

    @Test
    void completionSwapsMoneyAndReplacesEscrowRowsTogether() {
        escrow.put(alice.toString(), "alice-own-offer", 1);
        escrow.put(bob.toString(), "bob-own-offer", 1);
        EconomyStore.Result r = eco.swap(alice, bob, 500, 300, "Trade",
                () -> escrow.replaceInTransaction(5, owed("bob-offer", null)));
        assertTrue(r.ok());
        assertEquals(800, eco.find(alice));
        assertEquals(500, eco.find(bob));
        assertEquals("bob-offer", escrow.get(alice.toString()));  // alice is now owed what bob offered
        assertNull(escrow.get(bob.toString()));                   // alice offered nothing, so bob is owed nothing
    }

    @Test
    void failedMoneyCheckLeavesTheEscrowRowsAsTheOffers() {
        escrow.put(alice.toString(), "alice-own-offer", 1);
        AtomicInteger ran = new AtomicInteger();
        EconomyStore.Result r = eco.swap(alice, bob, 500, 400, "Trade", () -> {
            ran.incrementAndGet();
            escrow.replaceInTransaction(5, owed("x", "y"));
        });
        assertEquals(EconomyStore.Status.INSUFFICIENT_FUNDS, r.status());
        assertEquals(0, ran.get());
        assertEquals(1_000, eco.find(alice));
        assertEquals("alice-own-offer", escrow.get(alice.toString()));
        assertNull(escrow.get(bob.toString()));
    }

    @Test
    void anExceptionInTheEscrowStepRollsTheMoneyBack() {
        escrow.put(alice.toString(), "alice-own-offer", 1);
        assertThrows(IllegalStateException.class, () -> eco.swap(alice, bob, 500, 300, "Trade", () -> {
            escrow.replaceInTransaction(5, owed("bob-offer", "alice-offer"));
            throw new IllegalStateException("boom");
        }));
        assertEquals(1_000, eco.find(alice));
        assertEquals(300, eco.find(bob));
        assertEquals("alice-own-offer", escrow.get(alice.toString()));
        assertNull(escrow.get(bob.toString()));
        // the connection must still be usable afterwards (autocommit restored)
        assertTrue(eco.swap(alice, bob, 100, 0, "Trade").ok());
        assertEquals(900, eco.find(alice));
    }

    @Test
    void itemOnlyTradesStillSwapEscrowRowsInATransaction() {
        escrow.put(alice.toString(), "alice-own-offer", 1);
        escrow.put(bob.toString(), "bob-own-offer", 1);
        assertTrue(eco.swap(alice, bob, 0, 0, "Trade", () -> escrow.replaceInTransaction(5, owed("bob-offer", "alice-offer"))).ok());
        assertEquals("bob-offer", escrow.get(alice.toString()));
        assertEquals("alice-offer", escrow.get(bob.toString()));
        assertEquals(1_000, eco.find(alice));
        assertThrows(IllegalStateException.class, () -> eco.swap(alice, bob, 0, 0, "Trade", () -> {
            escrow.replaceInTransaction(6, owed(null, null));
            throw new IllegalStateException("boom");
        }));
        assertEquals("bob-offer", escrow.get(alice.toString())); // rolled back
    }
}
