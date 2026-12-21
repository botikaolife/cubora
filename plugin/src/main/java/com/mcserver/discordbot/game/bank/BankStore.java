package com.mcserver.discordbot.game.bank;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.economy.EconomyStore;
import com.mcserver.discordbot.game.util.Money;

import java.util.List;
import java.util.UUID;

/**
 * Bank accounts beside the wallet. Moving money between wallet and bank, and paying interest, each happens in one
 * transaction with its ledger line. Interest is paid lazily: whenever the account is touched, for the days since it was
 * last paid (at most {@link BankRules#MAX_CATCH_UP_DAYS}). Blocking: database thread only.
 */
public class BankStore {

    public enum Status { OK, INSUFFICIENT_FUNDS, FULL }

    public record Result(Status status, long wallet, long bank, long interest) {
        public boolean ok() { return status == Status.OK; }
    }

    public record TopEntry(UUID uuid, String name, long balance) { }

    /** Interest settings, cents and basis points. */
    public record Rates(long basisPoints, long capCents, long maxCents) { }

    private final Database db;
    private final EconomyStore economy;

    public BankStore(Database db, EconomyStore economy) {
        this.db = db;
        this.economy = economy;
    }

    private long[] row(UUID uuid) {
        return db.queryOne("SELECT balance, interest_day FROM mc_bank WHERE uuid = ?", r -> new long[]{r.getLong(1), r.getLong(2)}, uuid.toString());
    }

    /** Opens the account if needed and pays due interest; returns {balance, interest paid}. In the caller's transaction. */
    private long[] accrueWithin(UUID uuid, long today, Rates rates) {
        long[] row = row(uuid);
        if (row == null) {
            db.update("INSERT INTO mc_bank(uuid, balance, interest_day) VALUES (?, 0, ?)", uuid.toString(), today);
            return new long[]{0, 0};
        }
        long interest = BankRules.interest(row[0], row[1], today, rates.basisPoints(), rates.capCents(), rates.maxCents());
        long balance = row[0] + interest;
        if (row[1] != today || interest > 0) {
            db.update("UPDATE mc_bank SET balance = ?, interest_day = ? WHERE uuid = ?", balance, today, uuid.toString());
        }
        economy.recordWithin("BANK_INTEREST", "", uuid.toString(), interest, "system", "Bank interest");
        return new long[]{balance, interest};
    }

    public Result balance(UUID uuid, long today, Rates rates) {
        Result[] out = new Result[1];
        db.transaction(() -> {
            long[] acc = accrueWithin(uuid, today, rates);
            Long wallet = economy.find(uuid);
            out[0] = new Result(Status.OK, wallet == null ? 0 : wallet, acc[0], acc[1]);
        });
        return out[0];
    }

    /** Wallet to bank. */
    public Result deposit(UUID uuid, long cents, long today, Rates rates) {
        Result[] out = new Result[1];
        db.transaction(() -> {
            long[] acc = accrueWithin(uuid, today, rates);
            if (acc[0] + cents > Math.min(rates.maxCents(), Money.MAX_CENTS)) {
                out[0] = new Result(Status.FULL, -1, acc[0], acc[1]);
                return;
            }
            EconomyStore.Result taken = economy.withdrawWithin(uuid, cents, "BANK_DEPOSIT", uuid.toString(), "Into the bank");
            if (!taken.ok()) {
                out[0] = new Result(Status.INSUFFICIENT_FUNDS, taken.fromAfter(), acc[0], acc[1]);
                return;
            }
            db.update("UPDATE mc_bank SET balance = ? WHERE uuid = ?", acc[0] + cents, uuid.toString());
            out[0] = new Result(Status.OK, taken.fromAfter(), acc[0] + cents, acc[1]);
        });
        return out[0];
    }

    /** Bank to wallet. */
    public Result withdraw(UUID uuid, long cents, long today, Rates rates) {
        Result[] out = new Result[1];
        db.transaction(() -> {
            long[] acc = accrueWithin(uuid, today, rates);
            if (acc[0] < cents) {
                out[0] = new Result(Status.INSUFFICIENT_FUNDS, -1, acc[0], acc[1]);
                return;
            }
            EconomyStore.Result paid = economy.depositWithin(uuid, cents, "BANK_WITHDRAW", uuid.toString(), "Out of the bank");
            if (!paid.ok()) {
                out[0] = new Result(Status.FULL, -1, acc[0], acc[1]);
                return;
            }
            db.update("UPDATE mc_bank SET balance = ? WHERE uuid = ?", acc[0] - cents, uuid.toString());
            out[0] = new Result(Status.OK, paid.toAfter(), acc[0] - cents, acc[1]);
        });
        return out[0];
    }

    public List<TopEntry> top(int limit) {
        return db.query("SELECT b.uuid, COALESCE(p.name, b.uuid), b.balance FROM mc_bank b LEFT JOIN players p ON p.uuid = b.uuid"
                        + " WHERE b.balance > 0 ORDER BY b.balance DESC, b.uuid LIMIT ?",
                r -> new TopEntry(UUID.fromString(r.getString(1)), r.getString(2), r.getLong(3)), Math.max(1, limit));
    }
}
