package com.mcserver.discordbot.game.bounty;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.economy.EconomyStore;

import java.util.List;
import java.util.UUID;

/**
 * Bounties held in escrow: placing one takes the money from the setter and opens a row; killing the target pays every
 * open bounty on them to the killer; cancelling refunds the setter's own open bounties. Each step is one transaction
 * with its ledger lines, and only {@code OPEN} rows ever move money. Blocking: database thread only.
 */
public class BountyStore {

    public enum Status { OK, INSUFFICIENT_FUNDS, NONE, RECEIVER_FULL }

    public record Result(Status status, long amount, long balanceAfter, int count) {
        public boolean ok() { return status == Status.OK; }
    }

    public record Total(UUID target, String name, long amount, int count) { }

    private final Database db;
    private final EconomyStore economy;

    public BountyStore(Database db, EconomyStore economy) {
        this.db = db;
        this.economy = economy;
    }

    public Result place(UUID setter, String setterName, UUID target, String targetName, long cents, long now) {
        if (cents <= 0 || setter.equals(target)) throw new IllegalArgumentException("invalid bounty");
        Result[] out = new Result[1];
        db.transaction(() -> {
            EconomyStore.Result taken = economy.withdrawWithin(setter, cents, "BOUNTY_SET", setter.toString(), "Bounty on " + targetName);
            if (!taken.ok()) {
                out[0] = new Result(Status.INSUFFICIENT_FUNDS, cents, taken.fromAfter(), 0);
                return;
            }
            db.update("INSERT INTO mc_bounties(target_uuid, target_name, setter_uuid, setter_name, amount, status, created_at)"
                    + " VALUES (?,?,?,?,?, 'OPEN', ?)", target.toString(), targetName, setter.toString(), setterName, cents, now);
            out[0] = new Result(Status.OK, cents, taken.fromAfter(), 1);
        });
        return out[0];
    }

    /** Pays all open bounties on {@code target} to {@code killer}. NONE when there are none. */
    public Result claim(UUID target, UUID killer, long now) {
        if (target.equals(killer)) return new Result(Status.NONE, 0, -1, 0);
        Result[] out = new Result[1];
        db.transaction(() -> {
            long[] open = openTotal(target, null);
            if (open[1] == 0) {
                out[0] = new Result(Status.NONE, 0, -1, 0);
                return;
            }
            EconomyStore.Result paid = economy.depositWithin(killer, open[0], "BOUNTY_CLAIM", "system", "Bounty on " + target);
            if (!paid.ok()) {
                out[0] = new Result(Status.RECEIVER_FULL, open[0], -1, (int) open[1]);
                return;
            }
            db.update("UPDATE mc_bounties SET status = 'CLAIMED', closed_by = ?, closed_at = ? WHERE target_uuid = ? AND status = 'OPEN'",
                    killer.toString(), now, target.toString());
            out[0] = new Result(Status.OK, open[0], paid.toAfter(), (int) open[1]);
        });
        return out[0];
    }

    /** Refunds the open bounties {@code setter} placed on {@code target}. */
    public Result cancel(UUID setter, UUID target, long now) {
        Result[] out = new Result[1];
        db.transaction(() -> {
            long[] open = openTotal(target, setter);
            if (open[1] == 0) {
                out[0] = new Result(Status.NONE, 0, -1, 0);
                return;
            }
            EconomyStore.Result back = economy.depositWithin(setter, open[0], "BOUNTY_REFUND", setter.toString(), "Cancelled bounty on " + target);
            if (!back.ok()) {
                out[0] = new Result(Status.RECEIVER_FULL, open[0], -1, (int) open[1]);
                return;
            }
            db.update("UPDATE mc_bounties SET status = 'CANCELLED', closed_by = ?, closed_at = ?"
                    + " WHERE target_uuid = ? AND setter_uuid = ? AND status = 'OPEN'", setter.toString(), now, target.toString(), setter.toString());
            out[0] = new Result(Status.OK, open[0], back.toAfter(), (int) open[1]);
        });
        return out[0];
    }

    /** {sum, count} of open bounties on {@code target}, only those by {@code setter} when it is non-null. */
    private long[] openTotal(UUID target, UUID setter) {
        long[] t = setter == null
                ? db.queryOne("SELECT COALESCE(SUM(amount), 0), COUNT(*) FROM mc_bounties WHERE target_uuid = ? AND status = 'OPEN'",
                        r -> new long[]{r.getLong(1), r.getLong(2)}, target.toString())
                : db.queryOne("SELECT COALESCE(SUM(amount), 0), COUNT(*) FROM mc_bounties WHERE target_uuid = ? AND setter_uuid = ? AND status = 'OPEN'",
                        r -> new long[]{r.getLong(1), r.getLong(2)}, target.toString(), setter.toString());
        return t == null ? new long[]{0, 0} : t;
    }

    public Total total(UUID target) {
        long[] t = openTotal(target, null);
        return new Total(target, "", t[0], (int) t[1]);
    }

    /** Largest open bounties, summed per target. */
    public List<Total> top(int limit) {
        return db.query("SELECT target_uuid, MAX(target_name), SUM(amount), COUNT(*) FROM mc_bounties WHERE status = 'OPEN'"
                        + " GROUP BY target_uuid ORDER BY SUM(amount) DESC, target_uuid LIMIT ?",
                r -> new Total(UUID.fromString(r.getString(1)), r.getString(2), r.getLong(3), r.getInt(4)), Math.max(1, limit));
    }
}
