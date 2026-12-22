package com.mcserver.discordbot.game.chestshop;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.economy.EconomyStore;
import com.mcserver.discordbot.game.progress.DeliveryStore;
import com.mcserver.discordbot.game.shop.ShopCatalog;

import java.util.List;
import java.util.UUID;

/**
 * The database side of chest shops. Items are never only in memory: while they move, a row in {@code mc_shop_holds} says
 * whose they are, and whatever is still there at the next start goes to that player's {@code /collect}. Blocking.
 */
public final class ShopStore {

    public enum Status { OK, CUSTOMER_POOR, OWNER_POOR, FULL }

    /** @param hold the row that says whose the items are now @param paid what the receiver got after tax */
    public record Trade(Status status, long hold, long paid) { }

    public record Sale(String other, boolean customerBought, String label, int items, long cents, long at) { }

    /** What happened while the owner was away: sums of cents and numbers of trades. */
    public record Away(int sold, long earned, int bought, long spent) { }

    private static final class Refused extends RuntimeException {
        private final Status status;

        Refused(Status status) {
            super(status.name(), null, false, false);
            this.status = status;
        }
    }

    private final Database db;
    private final EconomyStore money;
    private final DeliveryStore deliveries;

    public ShopStore(Database db, EconomyStore money, DeliveryStore deliveries) {
        this.db = db;
        this.money = money;
        this.deliveries = deliveries;
    }

    public List<ShopBook.Shop> load() {
        return db.query("SELECT id, owner_uuid, owner_name, world, x, y, z, sign_x, sign_y, sign_z, item, label, amount, sell_cents, buy_cents FROM mc_chest_shops ORDER BY id",
                r -> new ShopBook.Shop(r.getLong(1), UUID.fromString(r.getString(2)), r.getString(3), new ShopBook.Spot(r.getString(4), r.getInt(5), r.getInt(6), r.getInt(7)),
                        new ShopBook.Spot(r.getString(4), r.getInt(8), r.getInt(9), r.getInt(10)), r.getString(11), r.getString(12), r.getInt(13), r.getLong(14), r.getLong(15)));
    }

    /** Stores a new shop and takes what it costs. Returns it with its number, or null when the owner can't pay. */
    public ShopBook.Shop create(ShopBook.Shop s, long cost, long now) {
        ShopBook.Shop[] made = new ShopBook.Shop[1];
        db.transaction(() -> {
            if (cost > 0 && !money.withdrawWithin(s.owner(), cost, "CHESTSHOP", s.owner().toString(), "New chest shop").ok()) return;
            db.update("INSERT INTO mc_chest_shops(owner_uuid, owner_name, world, x, y, z, sign_x, sign_y, sign_z, item, label, amount, sell_cents, buy_cents, created_at)"
                            + " VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                    s.owner().toString(), s.ownerName(), s.chest().world(), s.chest().x(), s.chest().y(), s.chest().z(), s.sign().x(), s.sign().y(), s.sign().z(),
                    s.item(), s.label(), s.lot(), s.sell(), s.buy(), now);
            long id = db.queryOne("SELECT last_insert_rowid()", r -> r.getLong(1));
            made[0] = new ShopBook.Shop(id, s.owner(), s.ownerName(), s.chest(), s.sign(), s.item(), s.label(), s.lot(), s.sell(), s.buy());
        });
        return made[0];
    }

    public void prices(long id, long sell, long buy) {
        db.update("UPDATE mc_chest_shops SET sell_cents = ?, buy_cents = ? WHERE id = ?", sell, buy, id);
    }

    public void rename(UUID owner, String name) {
        db.update("UPDATE mc_chest_shops SET owner_name = ? WHERE owner_uuid = ? AND owner_name <> ?", name, owner.toString(), name);
    }

    public void delete(long id) {
        db.update("DELETE FROM mc_chest_shops WHERE id = ?", id);
    }

    /**
     * Moves the money of a trade and writes down whose the items are, all or nothing. The items left the chest or the
     * customer before this. When it is refused, the hold names the one they came from.
     *
     * @param items the traded items, encoded; {@code count} is how many
     */
    public Trade trade(ShopBook.Shop shop, UUID customer, String customerName, boolean customerBuys, String items, int count, long cents, long taxPercent, long startingCents, long now) {
        money.ensureAccount(customer, startingCents);
        money.ensureAccount(shop.owner(), startingCents);
        UUID payer = customerBuys ? customer : shop.owner();
        UUID payee = customerBuys ? shop.owner() : customer;
        long tax = ShopCatalog.tax(cents, taxPercent);
        String note = count + "x " + shop.label() + " (shop " + shop.id() + ")";
        long[] hold = new long[1];
        try {
            db.transaction(() -> {
                if (!money.withdrawWithin(payer, cents, "CHESTSHOP", customer.toString(), note).ok()) throw new Refused(customerBuys ? Status.CUSTOMER_POOR : Status.OWNER_POOR);
                if (cents > tax && !money.depositWithin(payee, cents - tax, "CHESTSHOP", customer.toString(), note).ok()) throw new Refused(Status.FULL);
                db.update("INSERT INTO mc_chest_sales(shop_id, owner_uuid, other_uuid, other_name, kind, label, items, cents, tax, created_at) VALUES (?,?,?,?,?,?,?,?,?,?)",
                        shop.id(), shop.owner().toString(), customer.toString(), customerName, customerBuys ? "SOLD" : "BOUGHT", shop.label(), count, cents, tax, now);
                hold[0] = hold(payer, items, now);
            });
            return new Trade(Status.OK, hold[0], cents - tax);
        } catch (Refused r) {
            db.transaction(() -> hold[0] = hold(payee, items, now));
            return new Trade(r.status, hold[0], 0);
        }
    }

    private long hold(UUID whose, String items, long now) {
        db.update("INSERT INTO mc_shop_holds(uuid, item, created_at) VALUES (?,?,?)", whose.toString(), items, now);
        return db.queryOne("SELECT last_insert_rowid()", r -> r.getLong(1));
    }

    /** The items arrived. */
    public void release(long hold) {
        db.update("DELETE FROM mc_shop_holds WHERE id = ?", hold);
    }

    /** The items could not be handed over: they wait in {@code /collect}. {@code left} is what is left of them. */
    public void deliver(long hold, UUID whose, String left, long now) {
        db.transaction(() -> {
            if (db.update("DELETE FROM mc_shop_holds WHERE id = ?", hold) > 0) deliveries.add(whose, left, "Chest shop", now);
        });
    }

    /** Items without a hold, after a database error: straight to {@code /collect}. */
    public void keep(UUID whose, String items, long now) {
        deliveries.add(whose, items, "Chest shop", now);
    }

    /** Trades a stopped server left half done. Returns how many. */
    public int recover(long now) {
        int[] n = new int[1];
        db.transaction(() -> {
            for (String[] row : db.query("SELECT uuid, item FROM mc_shop_holds ORDER BY id", r -> new String[] {r.getString(1), r.getString(2)})) {
                deliveries.add(UUID.fromString(row[0]), row[1], "Chest shop", now);
                n[0]++;
            }
            db.update("DELETE FROM mc_shop_holds");
        });
        return n[0];
    }

    // ---- the list of sales

    /** Newest first. */
    public List<Sale> sales(UUID owner, int limit) {
        return db.query("SELECT other_name, kind, label, items, CASE kind WHEN 'SOLD' THEN cents - tax ELSE cents END, created_at FROM mc_chest_sales WHERE owner_uuid = ? ORDER BY id DESC LIMIT ?",
                r -> new Sale(r.getString(1), r.getString(2).equals("SOLD"), r.getString(3), r.getInt(4), r.getLong(5), r.getLong(6)), owner.toString(), limit);
    }

    /** Sums up what the owner has not heard of yet and marks it as told. */
    public Away away(UUID owner) {
        Away[] out = new Away[1];
        db.transaction(() -> {
            out[0] = db.queryOne("SELECT COALESCE(SUM(kind = 'SOLD'), 0), COALESCE(SUM(CASE kind WHEN 'SOLD' THEN cents - tax END), 0), COALESCE(SUM(kind = 'BOUGHT'), 0),"
                            + " COALESCE(SUM(CASE kind WHEN 'BOUGHT' THEN cents END), 0) FROM mc_chest_sales WHERE owner_uuid = ? AND told = 0",
                    r -> new Away(r.getInt(1), r.getLong(2), r.getInt(3), r.getLong(4)), owner.toString());
            db.update("UPDATE mc_chest_sales SET told = 1 WHERE owner_uuid = ? AND told = 0", owner.toString());
        });
        return out[0];
    }

    public void prune(long before) {
        db.update("DELETE FROM mc_chest_sales WHERE created_at < ?", before);
    }
}
