package com.mcserver.discordbot.game.rewards;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.economy.EconomyStore;
import com.mcserver.discordbot.game.util.Money;

import java.util.List;
import java.util.UUID;

/**
 * Daily reward claims. A claim writes its {@code mc_daily_claims} row and the ledger deposit in one transaction, and
 * the row's primary key (player, day) makes a second claim on the same day impossible. Blocking: database thread only.
 */
public class DailyStore {

    public enum Status { OK, ALREADY_CLAIMED, RECEIVER_FULL }

    public record Claim(Status status, long streak, long amount, long balanceAfter) { }

    /** Last claim of a player: {@code day} is -1 when they never claimed. */
    public record Last(long day, long streak) { }

    public record TopEntry(UUID uuid, String name, long streak) { }

    private final Database db;
    private final EconomyStore economy;

    public DailyStore(Database db, EconomyStore economy) {
        this.db = db;
        this.economy = economy;
    }

    public Last last(UUID uuid) {
        Last last = db.queryOne("SELECT day, streak FROM mc_daily_claims WHERE uuid = ? ORDER BY day DESC LIMIT 1",
                r -> new Last(r.getLong(1), r.getLong(2)), uuid.toString());
        return last == null ? new Last(-1, 0) : last;
    }

    /** Claims {@code today}'s reward. Amounts are cents. */
    public Claim claim(UUID uuid, long today, long baseCents, long bonusCents, long capDays, long now) {
        Claim[] out = new Claim[1];
        db.transaction(() -> {
            Last last = last(uuid);
            long streak = DailyRules.nextStreak(last.day(), last.streak(), today);
            if (streak == 0) {
                out[0] = new Claim(Status.ALREADY_CLAIMED, last.streak(), 0, -1);
                return;
            }
            long amount = Math.min(Money.MAX_CENTS, DailyRules.payout(baseCents, bonusCents, streak, capDays));
            long balance = -1;
            if (amount > 0) {
                EconomyStore.Result paid = economy.depositWithin(uuid, amount, "DAILY", "system", "Daily reward, day " + streak);
                if (!paid.ok()) {
                    out[0] = new Claim(Status.RECEIVER_FULL, streak, amount, -1);
                    return;
                }
                balance = paid.toAfter();
            }
            db.update("INSERT INTO mc_daily_claims(uuid, day, streak, amount, claimed_at) VALUES (?,?,?,?,?)",
                    uuid.toString(), today, streak, amount, now);
            out[0] = new Claim(Status.OK, streak, amount, balance);
        });
        return out[0];
    }

    /** Longest streaks still alive (claimed today or yesterday). */
    public List<TopEntry> topStreaks(long today, int limit) {
        return db.query("SELECT c.uuid, COALESCE(p.name, c.uuid), c.streak FROM mc_daily_claims c"
                        + " LEFT JOIN players p ON p.uuid = c.uuid"
                        + " WHERE c.day >= ? AND c.day = (SELECT MAX(day) FROM mc_daily_claims d WHERE d.uuid = c.uuid)"
                        + " ORDER BY c.streak DESC, c.uuid LIMIT ?",
                r -> new TopEntry(UUID.fromString(r.getString(1)), r.getString(2), r.getLong(3)), today - 1, Math.max(1, limit));
    }
}
