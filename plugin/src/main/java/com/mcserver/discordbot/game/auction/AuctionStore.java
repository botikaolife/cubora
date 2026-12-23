package com.mcserver.discordbot.game.auction;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.economy.EconomyStore;
import com.mcserver.discordbot.game.progress.DeliveryStore;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The auction house. A listing holds its item (encoded) from the moment it is listed; every outcome - sold, won,
 * expired, cancelled - moves the item into a delivery box and the money through the ledger in the same transaction,
 * and only an {@code ACTIVE} row can change. A bid takes the bidder's money at once and refunds the bid it beats.
 * Blocking: database thread only.
 */
public class AuctionStore {

    public enum Status { OK, NOT_FOUND, NOT_ACTIVE, OWN_LISTING, TOO_LOW, INSUFFICIENT_FUNDS, RECEIVER_FULL, WRONG_KIND, HAS_BIDS, LIMIT }

    public record Result(Status status, long amount, long balanceAfter) {
        public boolean ok() { return status == Status.OK; }
    }

    public record Listing(long id, UUID seller, String sellerName, String item, String summary, String kind, long price,
                          Long bid, UUID bidder, String bidderName, String status, long expiresAt) {
        public boolean bidding() { return kind.equals("BID"); }
    }

    /** What settling expired listings did, for messages: who to tell what. */
    public record Settled(long id, UUID seller, UUID winner, String summary, long price) { }

    private final Database db;
    private final EconomyStore economy;
    private final DeliveryStore deliveries;

    public AuctionStore(Database db, EconomyStore economy, DeliveryStore deliveries) {
        this.db = db;
        this.economy = economy;
        this.deliveries = deliveries;
    }

    private static Listing map(java.sql.ResultSet r) throws java.sql.SQLException {
        long bid = r.getLong(8);
        boolean hasBid = !r.wasNull();
        String bidder = r.getString(9);
        return new Listing(r.getLong(1), UUID.fromString(r.getString(2)), r.getString(3), r.getString(4), r.getString(5), r.getString(6),
                r.getLong(7), hasBid ? bid : null, bidder == null ? null : UUID.fromString(bidder), r.getString(10), r.getString(11), r.getLong(12));
    }

    private static final String COLUMNS = "id, seller_uuid, seller_name, item, summary, kind, price, bid, bidder_uuid, bidder_name, status, expires_at";

    public Listing find(long id) {
        return db.queryOne("SELECT " + COLUMNS + " FROM mc_auctions WHERE id = ?", AuctionStore::map, id);
    }

    public List<Listing> active(long now, int limit) {
        return db.query("SELECT " + COLUMNS + " FROM mc_auctions WHERE status = 'ACTIVE' AND expires_at > ? ORDER BY id DESC LIMIT ?",
                AuctionStore::map, now, Math.max(1, limit));
    }

    public List<Listing> bySeller(UUID seller) {
        return db.query("SELECT " + COLUMNS + " FROM mc_auctions WHERE seller_uuid = ? AND status = 'ACTIVE' ORDER BY id DESC",
                AuctionStore::map, seller.toString());
    }

    /** Lists an item, charging {@code feeCents} (0 = free). The item data was already taken from the player. */
    public Result list(UUID seller, String sellerName, String item, String summary, boolean bidding, long price, long feeCents,
                       int maxActive, long now, long expiresAt) {
        Result[] out = new Result[1];
        long[] id = {0};
        db.transaction(() -> {
            Integer active = db.queryOne("SELECT COUNT(*) FROM mc_auctions WHERE seller_uuid = ? AND status = 'ACTIVE'", r -> r.getInt(1), seller.toString());
            if (active != null && active >= maxActive) {
                out[0] = new Result(Status.LIMIT, maxActive, -1);
                return;
            }
            long balance = -1;
            if (feeCents > 0) {
                EconomyStore.Result fee = economy.withdrawWithin(seller, feeCents, "AUCTION_FEE", seller.toString(), "Listing " + summary);
                if (!fee.ok()) {
                    out[0] = new Result(Status.INSUFFICIENT_FUNDS, feeCents, fee.fromAfter());
                    return;
                }
                balance = fee.fromAfter();
            }
            db.update("INSERT INTO mc_auctions(seller_uuid, seller_name, item, summary, kind, price, status, created_at, expires_at)"
                            + " VALUES (?,?,?,?,?,?, 'ACTIVE', ?, ?)",
                    seller.toString(), sellerName, item, summary, bidding ? "BID" : "FIXED", price, now, expiresAt);
            id[0] = db.queryOne("SELECT last_insert_rowid()", r -> r.getLong(1));
            out[0] = new Result(Status.OK, id[0], balance);
        });
        return out[0];
    }

    /** Buys a fixed-price listing: the item goes to the buyer's delivery box, the price minus tax to the seller. */
    public Result buy(long id, UUID buyer, long taxPercent, long now) {
        Result[] out = new Result[1];
        db.transaction(() -> {
            Listing l = find(id);
            Status refusal = l == null ? Status.NOT_FOUND : !l.status().equals("ACTIVE") || l.expiresAt() <= now ? Status.NOT_ACTIVE
                    : l.bidding() ? Status.WRONG_KIND : l.seller().equals(buyer) ? Status.OWN_LISTING : null;
            if (refusal != null) {
                out[0] = new Result(refusal, 0, -1);
                return;
            }
            EconomyStore.Result paid = economy.withdrawWithin(buyer, l.price(), "AUCTION_BUY", buyer.toString(), "#" + id + " " + l.summary());
            if (!paid.ok()) {
                out[0] = new Result(Status.INSUFFICIENT_FUNDS, l.price(), paid.fromAfter());
                return;
            }
            long toSeller = AuctionRules.sellerGets(l.price(), taxPercent);
            if (toSeller > 0 && !economy.depositWithin(l.seller(), toSeller, "AUCTION_SALE", "system", "#" + id + " " + l.summary()).ok()) {
                throw new IllegalStateException("seller balance is full"); // rolls back the buyer's payment too
            }
            close(id, "SOLD", buyer, now);
            deliveries.add(buyer, l.item(), "Auction #" + id, now);
            out[0] = new Result(Status.OK, l.price(), paid.fromAfter());
        });
        return out[0];
    }

    /** Places a bid: takes it from the bidder and refunds the bid it beats. */
    public Result bid(long id, UUID bidder, String bidderName, long amount, long stepPercent, long now, long antiSnipeSeconds) {
        Result[] out = new Result[1];
        db.transaction(() -> {
            Listing l = find(id);
            Status refusal = l == null ? Status.NOT_FOUND : !l.status().equals("ACTIVE") || l.expiresAt() <= now ? Status.NOT_ACTIVE
                    : !l.bidding() ? Status.WRONG_KIND : l.seller().equals(bidder) ? Status.OWN_LISTING : null;
            if (refusal != null) {
                out[0] = new Result(refusal, 0, -1);
                return;
            }
            long minimum = AuctionRules.minimumBid(l.price(), l.bid(), stepPercent);
            if (amount < minimum) {
                out[0] = new Result(Status.TOO_LOW, minimum, -1);
                return;
            }
            EconomyStore.Result taken = economy.withdrawWithin(bidder, amount, "AUCTION_BID", bidder.toString(), "#" + id + " " + l.summary());
            if (!taken.ok()) {
                out[0] = new Result(Status.INSUFFICIENT_FUNDS, amount, taken.fromAfter());
                return;
            }
            if (l.bid() != null && !economy.depositWithin(l.bidder(), l.bid(), "AUCTION_REFUND", "system", "Outbid on #" + id).ok()) {
                throw new IllegalStateException("previous bidder's balance is full");
            }
            long expires = AuctionRules.extendedExpiry(l.expiresAt(), now, antiSnipeSeconds);
            db.update("UPDATE mc_auctions SET bid = ?, bidder_uuid = ?, bidder_name = ?, expires_at = ? WHERE id = ? AND status = 'ACTIVE'",
                    amount, bidder.toString(), bidderName, expires, id);
            out[0] = new Result(Status.OK, amount, taken.fromAfter());
        });
        return out[0];
    }

    /** The seller takes a listing down; refused once somebody has bid. The item goes back to the seller's delivery box. */
    public Result cancel(long id, UUID seller, boolean staff, long now) {
        Result[] out = new Result[1];
        db.transaction(() -> {
            Listing l = find(id);
            Status refusal = l == null || (!staff && !l.seller().equals(seller)) ? Status.NOT_FOUND
                    : !l.status().equals("ACTIVE") ? Status.NOT_ACTIVE : null;
            if (refusal != null) {
                out[0] = new Result(refusal, 0, -1);
                return;
            }
            if (l.bid() != null) {
                if (!staff) {
                    out[0] = new Result(Status.HAS_BIDS, 0, -1);
                    return;
                }
                if (!economy.depositWithin(l.bidder(), l.bid(), "AUCTION_REFUND", "system", "Cancelled #" + id).ok()) {
                    throw new IllegalStateException("bidder's balance is full");
                }
            }
            close(id, "CANCELLED", null, now);
            deliveries.add(l.seller(), l.item(), "Auction #" + id + " cancelled", now);
            out[0] = new Result(Status.OK, 0, -1);
        });
        return out[0];
    }

    /** Ends every listing whose time is up: won auctions pay the seller and deliver to the winner; the rest go back. */
    public List<Settled> settle(long now, long taxPercent) {
        List<Settled> done = new ArrayList<>();
        List<Listing> due = db.query("SELECT " + COLUMNS + " FROM mc_auctions WHERE status = 'ACTIVE' AND expires_at <= ? ORDER BY id LIMIT 100",
                AuctionStore::map, now);
        for (Listing l : due) {
            try {
                db.transaction(() -> {
                    if (l.bid() != null) {
                        long toSeller = AuctionRules.sellerGets(l.bid(), taxPercent);
                        if (toSeller > 0 && !economy.depositWithin(l.seller(), toSeller, "AUCTION_SALE", "system", "#" + l.id() + " " + l.summary()).ok()) {
                            throw new IllegalStateException("seller balance is full");
                        }
                        close(l.id(), "SOLD", l.bidder(), now);
                        deliveries.add(l.bidder(), l.item(), "Won auction #" + l.id(), now);
                        done.add(new Settled(l.id(), l.seller(), l.bidder(), l.summary(), l.bid()));
                    } else {
                        close(l.id(), "EXPIRED", null, now);
                        deliveries.add(l.seller(), l.item(), "Auction #" + l.id() + " expired", now);
                        done.add(new Settled(l.id(), l.seller(), null, l.summary(), 0));
                    }
                });
            } catch (RuntimeException e) {
                // Stays ACTIVE and is tried again on the next pass (for example once the seller has room for the money).
            }
        }
        return done;
    }

    private void close(long id, String status, UUID buyer, long now) {
        int changed = db.update("UPDATE mc_auctions SET status = ?, buyer_uuid = ?, closed_at = ? WHERE id = ? AND status = 'ACTIVE'",
                status, buyer == null ? null : buyer.toString(), now, id);
        if (changed != 1) throw new IllegalStateException("listing " + id + " changed meanwhile");
    }
}
