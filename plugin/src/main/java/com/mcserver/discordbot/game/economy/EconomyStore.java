package com.mcserver.discordbot.game.economy;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.util.Money;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * The money ledger. Every method here is blocking and runs its statements in one SQLite transaction,
 * so a balance change and its {@code eco_log} line either both happen or neither does. Amounts are
 * whole cents. Call from the database thread (see {@link EconomyService}).
 */
public class EconomyStore {

    public enum Status { OK, INSUFFICIENT_FUNDS, RECEIVER_FULL, INVALID }

    /** Outcome of a money movement, with the balances afterwards (-1 when not applicable). */
    public record Result(Status status, long fromAfter, long toAfter) {
        public boolean ok() { return status == Status.OK; }
    }

    public record TopEntry(UUID uuid, String name, long balance) { }

    public record LogEntry(long id, long createdAt, String type, String fromUuid, String toUuid, String fromName,
                           String toName, long amount, long fromAfter, long toAfter, String actor, String note) { }

    private static final Result INVALID = new Result(Status.INVALID, -1, -1);

    private final Database db;

    public EconomyStore(Database db) {
        this.db = db;
    }

    /** The balance, or null if the player has no account yet. */
    public Long find(UUID uuid) {
        return db.queryOne("SELECT balance FROM balances WHERE uuid = ?", row -> row.getLong(1), uuid.toString());
    }

    /** Creates the account with the starting balance if it does not exist yet; returns the current balance. */
    public long ensureAccount(UUID uuid, long startingCents) {
        long[] out = new long[1];
        db.transaction(() -> out[0] = openAccount(uuid, startingCents));
        return out[0];
    }

    /** Body of {@link #ensureAccount}; must run inside a transaction. */
    private long openAccount(UUID uuid, long startingCents) {
        Long existing = find(uuid);
        if (existing != null) return existing;
        long start = Math.max(0, Math.min(startingCents, Money.MAX_CENTS));
        db.update("INSERT INTO balances(uuid, balance, updated_at) VALUES (?,?,?)", uuid.toString(), start, now());
        if (start > 0) log("START", "", uuid.toString(), start, -1, start, "system", "Starting balance");
        return start;
    }

    private long balanceOrZero(UUID uuid) {
        Long b = find(uuid);
        return b == null ? 0 : b;
    }

    /** Moves money between two players. Fails without changing anything on insufficient funds or a full receiver. */
    public Result transfer(UUID from, UUID to, long cents, String note) {
        return transfer(from, to, cents, note, -1);
    }

    /**
     * Like {@link #transfer(UUID, UUID, long, String)}, but first opens any missing account with
     * {@code startingCents}, so being paid before your first account exists never costs you the starting balance.
     * A negative {@code startingCents} opens nothing up front.
     */
    public Result transfer(UUID from, UUID to, long cents, String note, long startingCents) {
        if (cents <= 0 || from.equals(to)) return INVALID;
        Result[] out = new Result[1];
        db.transaction(() -> {
            if (startingCents >= 0) {
                openAccount(from, startingCents);
                openAccount(to, startingCents);
            }
            long fromBalance = balanceOrZero(from);
            long toBalance = balanceOrZero(to);
            if (fromBalance < cents) {
                out[0] = new Result(Status.INSUFFICIENT_FUNDS, fromBalance, toBalance);
                return;
            }
            if (toBalance + cents > Money.MAX_CENTS) {
                out[0] = new Result(Status.RECEIVER_FULL, fromBalance, toBalance);
                return;
            }
            write(from, fromBalance - cents);
            write(to, toBalance + cents);
            log("PAY", from.toString(), to.toString(), cents, fromBalance - cents, toBalance + cents, from.toString(), note);
            out[0] = new Result(Status.OK, fromBalance - cents, toBalance + cents);
        });
        return out[0];
    }

    /**
     * Two players swap money in one atomic step (trading): {@code aGives} goes a to b and {@code bGives} goes b to a.
     * Either amount may be 0. Nothing changes unless both sides can afford it.
     */
    public Result swap(UUID a, UUID b, long aGives, long bGives, String note) {
        return swap(a, b, aGives, bGives, note, null);
    }

    /**
     * Same as {@link #swap(UUID, UUID, long, long, String)}, and {@code alsoInTransaction} (may be null) runs in the
     * same SQL transaction once the money checks have passed: if it throws, the money does not move and the exception
     * propagates; if the money checks fail it does not run. Trading uses it to swap the escrow rows atomically.
     */
    public Result swap(UUID a, UUID b, long aGives, long bGives, String note, Runnable alsoInTransaction) {
        if (aGives < 0 || bGives < 0 || a.equals(b)) return INVALID;
        if (aGives == 0 && bGives == 0) {
            if (alsoInTransaction != null) db.transaction(alsoInTransaction);
            return new Result(Status.OK, balanceOrZero(a), balanceOrZero(b));
        }
        Result[] out = new Result[1];
        db.transaction(() -> {
            long aBalance = balanceOrZero(a);
            long bBalance = balanceOrZero(b);
            if (aBalance < aGives || bBalance < bGives) {
                out[0] = new Result(Status.INSUFFICIENT_FUNDS, aBalance, bBalance);
                return;
            }
            long aAfter = aBalance - aGives + bGives;
            long bAfter = bBalance - bGives + aGives;
            if (aAfter > Money.MAX_CENTS || bAfter > Money.MAX_CENTS) {
                out[0] = new Result(Status.RECEIVER_FULL, aBalance, bBalance);
                return;
            }
            write(a, aAfter);
            write(b, bAfter);
            if (aGives > 0) log("TRADE", a.toString(), b.toString(), aGives, aAfter, bAfter, a.toString(), note);
            if (bGives > 0) log("TRADE", b.toString(), a.toString(), bGives, bAfter, aAfter, b.toString(), note);
            if (alsoInTransaction != null) alsoInTransaction.run();
            out[0] = new Result(Status.OK, aAfter, bAfter);
        });
        return out[0];
    }

    /** Adds money out of thin air (admin, rewards). */
    public Result deposit(UUID to, long cents, String type, String actor, String note) {
        if (cents <= 0) return INVALID;
        Result[] out = new Result[1];
        db.transaction(() -> out[0] = depositWithin(to, cents, type, actor, note));
        return out[0];
    }

    /**
     * Body of {@link #deposit}, for stores that already run inside {@code db.transaction} and must move money
     * together with their own rows (rewards, banknotes, bounties). Never opens a transaction of its own:
     * SQLite has no nested transactions here, so an inner commit would commit the caller's work early.
     */
    public Result depositWithin(UUID to, long cents, String type, String actor, String note) {
        if (cents <= 0) return INVALID;
        long before = balanceOrZero(to);
        if (before + cents > Money.MAX_CENTS) return new Result(Status.RECEIVER_FULL, -1, before);
        write(to, before + cents);
        log(type, "", to.toString(), cents, -1, before + cents, actor, note);
        return new Result(Status.OK, -1, before + cents);
    }

    /**
     * Writes a ledger line without touching a wallet, for money that moves inside another account (bank interest,
     * bank deposits shown from the bank side). Must run inside the caller's transaction.
     */
    public void recordWithin(String type, String from, String to, long amount, String actor, String note) {
        if (amount > 0) log(type, from == null ? "" : from, to == null ? "" : to, amount, -1, -1, actor, note);
    }

    /** Removes money (admin, fees). */
    public Result withdraw(UUID from, long cents, String type, String actor, String note) {
        if (cents <= 0) return INVALID;
        Result[] out = new Result[1];
        db.transaction(() -> out[0] = withdrawWithin(from, cents, type, actor, note));
        return out[0];
    }

    /** Body of {@link #withdraw}; same rules as {@link #depositWithin}. */
    public Result withdrawWithin(UUID from, long cents, String type, String actor, String note) {
        if (cents <= 0) return INVALID;
        long before = balanceOrZero(from);
        if (before < cents) return new Result(Status.INSUFFICIENT_FUNDS, before, -1);
        write(from, before - cents);
        log(type, from.toString(), "", cents, before - cents, -1, actor, note);
        return new Result(Status.OK, before - cents, -1);
    }

    /** Sets an exact balance (0 allowed). The log records the difference. */
    public Result set(UUID uuid, long cents, String actor, String note) {
        if (cents < 0 || cents > Money.MAX_CENTS) return INVALID;
        Result[] out = new Result[1];
        db.transaction(() -> {
            long before = balanceOrZero(uuid);
            write(uuid, cents);
            long delta = Math.abs(cents - before);
            if (delta > 0 || before == 0) {
                String detail = (note.isEmpty() ? "" : note + " ") + "(was " + before + " cents)";
                // A lowered balance is logged as money leaving the player, so history shows it as "-".
                if (cents < before) log("SET", uuid.toString(), "", delta, cents, -1, actor, detail);
                else log("SET", "", uuid.toString(), delta, -1, cents, actor, detail);
            }
            out[0] = new Result(Status.OK, -1, cents);
        });
        return out[0];
    }

    /**
     * Takes over a balance from another plugin. Without {@code replace} someone who already has an account keeps it.
     * Returns whether anything was written. Must run inside the caller's transaction.
     */
    public boolean importWithin(UUID uuid, long cents, boolean replace, String type, String actor, String note) {
        if (cents < 0 || cents > Money.MAX_CENTS) return false;
        Long before = find(uuid);
        if (before != null && !replace) return false;
        write(uuid, cents);
        long had = before == null ? 0 : before;
        // Money that went down is logged as leaving the player, like in set().
        if (cents >= had) log(type, "", uuid.toString(), cents - had, -1, cents, actor, note);
        else log(type, uuid.toString(), "", had - cents, cents, -1, actor, note);
        return true;
    }

    private void write(UUID uuid, long balance) {
        db.update("INSERT INTO balances(uuid, balance, updated_at) VALUES (?,?,?)"
                        + " ON CONFLICT(uuid) DO UPDATE SET balance = excluded.balance, updated_at = excluded.updated_at",
                uuid.toString(), balance, now());
    }

    private void log(String type, String from, String to, long amount, long fromAfter, long toAfter, String actor, String note) {
        db.update("INSERT INTO eco_log(created_at, type, from_uuid, to_uuid, amount, from_after, to_after, actor, note)"
                        + " VALUES (?,?,?,?,?,?,?,?,?)",
                now(), type, from, to, amount, fromAfter < 0 ? null : fromAfter, toAfter < 0 ? null : toAfter, actor, note);
    }

    public List<TopEntry> top(int limit, int offset) {
        return db.query("SELECT b.uuid, COALESCE(p.name, b.uuid), b.balance FROM balances b"
                        + " LEFT JOIN players p ON p.uuid = b.uuid ORDER BY b.balance DESC, b.uuid LIMIT ? OFFSET ?",
                row -> new TopEntry(UUID.fromString(row.getString(1)), row.getString(2), row.getLong(3)), limit, offset);
    }

    /** Number of accounts and the total money in circulation, as {count, sum}. */
    public long[] totals() {
        long[] t = db.queryOne("SELECT COUNT(*), COALESCE(SUM(balance), 0) FROM balances",
                row -> new long[]{row.getLong(1), row.getLong(2)});
        return t == null ? new long[]{0, 0} : t;
    }

    /** Newest first. */
    public List<LogEntry> history(UUID uuid, int limit, int offset) {
        String id = uuid.toString();
        return db.query("SELECT l.id, l.created_at, l.type, l.from_uuid, l.to_uuid,"
                        + " COALESCE(pf.name, l.from_uuid), COALESCE(pt.name, l.to_uuid), l.amount,"
                        + " COALESCE(l.from_after, -1), COALESCE(l.to_after, -1), l.actor, l.note"
                        + " FROM eco_log l LEFT JOIN players pf ON pf.uuid = l.from_uuid LEFT JOIN players pt ON pt.uuid = l.to_uuid"
                        + " WHERE l.from_uuid = ? OR l.to_uuid = ? ORDER BY l.id DESC LIMIT ? OFFSET ?",
                row -> new LogEntry(row.getLong(1), row.getLong(2), row.getString(3), row.getString(4), row.getString(5),
                        row.getString(6), row.getString(7), row.getLong(8), row.getLong(9), row.getLong(10),
                        row.getString(11), row.getString(12)), id, id, limit, offset);
    }

    private static long now() {
        return Instant.now().getEpochSecond();
    }
}
