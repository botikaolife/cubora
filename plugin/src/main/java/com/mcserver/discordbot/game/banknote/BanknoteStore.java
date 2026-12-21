package com.mcserver.discordbot.game.banknote;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.economy.EconomyStore;

import java.util.UUID;

/**
 * Banknotes: money taken from a balance and held by a paper item until someone redeems it. The {@code mc_banknotes}
 * row, not the item, is the truth: a note can be redeemed once, so a copied or duplicated item is worth nothing.
 * Each method is one transaction together with its ledger line. Blocking: database thread only.
 */
public class BanknoteStore {

    public enum Status { OK, INSUFFICIENT_FUNDS, UNKNOWN, ALREADY_REDEEMED, RECEIVER_FULL }

    public record Result(Status status, long amount, long balanceAfter) {
        public boolean ok() { return status == Status.OK; }
    }

    private final Database db;
    private final EconomyStore economy;

    public BanknoteStore(Database db, EconomyStore economy) {
        this.db = db;
        this.economy = economy;
    }

    /** Takes {@code cents} from the issuer and records note {@code id}. */
    public Result issue(String id, UUID issuer, long cents, long now) {
        if (cents <= 0) throw new IllegalArgumentException("amount must be positive");
        Result[] out = new Result[1];
        db.transaction(() -> {
            EconomyStore.Result taken = economy.withdrawWithin(issuer, cents, "NOTE_WITHDRAW", issuer.toString(), "Banknote " + id);
            if (!taken.ok()) {
                out[0] = new Result(Status.INSUFFICIENT_FUNDS, cents, taken.fromAfter());
                return;
            }
            db.update("INSERT INTO mc_banknotes(id, issuer_uuid, amount, created_at) VALUES (?,?,?,?)", id, issuer.toString(), cents, now);
            out[0] = new Result(Status.OK, cents, taken.fromAfter());
        });
        return out[0];
    }

    /** Pays note {@code id} to {@code redeemer} and marks it spent; refused if it was spent before. */
    public Result redeem(String id, UUID redeemer, long now) {
        Result[] out = new Result[1];
        db.transaction(() -> {
            Object[] row = db.queryOne("SELECT amount, redeemed_at FROM mc_banknotes WHERE id = ?",
                    r -> new Object[]{r.getLong(1), r.getObject(2)}, id);
            if (row == null) {
                out[0] = new Result(Status.UNKNOWN, 0, -1);
                return;
            }
            long amount = (Long) row[0];
            if (row[1] != null) {
                out[0] = new Result(Status.ALREADY_REDEEMED, amount, -1);
                return;
            }
            EconomyStore.Result paid = economy.depositWithin(redeemer, amount, "NOTE_REDEEM", redeemer.toString(), "Banknote " + id);
            if (!paid.ok()) {
                out[0] = new Result(Status.RECEIVER_FULL, amount, -1);
                return;
            }
            int marked = db.update("UPDATE mc_banknotes SET redeemed_by = ?, redeemed_at = ? WHERE id = ? AND redeemed_at IS NULL",
                    redeemer.toString(), now, id);
            if (marked != 1) throw new IllegalStateException("banknote " + id + " was redeemed concurrently");
            out[0] = new Result(Status.OK, amount, paid.toAfter());
        });
        return out[0];
    }

    /** Money held by notes nobody has redeemed yet, as {count, cents}. */
    public long[] outstanding() {
        long[] t = db.queryOne("SELECT COUNT(*), COALESCE(SUM(amount), 0) FROM mc_banknotes WHERE redeemed_at IS NULL",
                r -> new long[]{r.getLong(1), r.getLong(2)});
        return t == null ? new long[]{0, 0} : t;
    }
}
