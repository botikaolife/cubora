package com.mcserver.discordbot.game.arena;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.progress.Progression;
import com.mcserver.discordbot.game.progress.RewardSpec;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Pays rewards for arena matches and server events, and keeps a list of what was paid for what. A reward is paid once
 * per {@code source}, player and label, however often it is asked for. Blocking: database thread, outside a transaction.
 */
public final class PlayRewards {

    public record Paid(long id, String source, String player, String reward, long at) { }

    private final Database db;
    private final Progression progression;
    private final Supplier<String> currency;
    private final Supplier<Boolean> money;

    /** @param money whether the economy module runs; without it money rewards are skipped */
    public PlayRewards(Database db, Progression progression, Supplier<String> currency, Supplier<Boolean> money) {
        this.db = db;
        this.progression = progression;
        this.currency = currency;
        this.money = money;
    }

    /** Pays each reward that was not paid yet and tells the player. Returns what was paid now, in words. */
    public List<String> pay(UUID player, List<RewardSpec> rewards, String source, String label, String why) {
        List<String> got = new ArrayList<>();
        long now = Instant.now().getEpochSecond();
        boolean items = false;
        for (RewardSpec r : rewards) {
            if (r.type() == RewardSpec.Type.MONEY && !money.get()) continue;
            boolean[] paid = {false};
            String text = r.describe(currency.get());
            try {
                db.transaction(() -> {
                    if (db.update("INSERT INTO mc_play_rewards(source, uuid, label, reward, created_at) VALUES (?,?,?,?,?) ON CONFLICT DO NOTHING",
                            source, player.toString(), label, text, now) == 0) return;
                    progression.grantWithin(player, r, why, now);
                    paid[0] = true;
                });
            } catch (RuntimeException e) {
                progression.tell(player, "§cYour reward could not be paid: " + text + ". Please tell staff (" + source + ").");
                continue;
            }
            if (!paid[0]) continue;
            got.add(text);
            items |= r.type() == RewardSpec.Type.ITEM;
        }
        if (!got.isEmpty()) progression.tell(player, "§6" + why + ": §e" + String.join(", ", got) + (items ? "§7 - items wait in /collect" : ""));
        return got;
    }

    /** How many rewards a player got for one source and label. */
    public int count(UUID player, String source, String label) {
        Integer n = db.queryOne("SELECT COUNT(*) FROM mc_play_rewards WHERE source = ? AND uuid = ? AND label = ?", r -> r.getInt(1), source, player.toString(), label);
        return n == null ? 0 : n;
    }

    /** How many different matches paid this player since a moment. */
    public int matchesPaidSince(UUID player, long since) {
        Integer n = db.queryOne("SELECT COUNT(DISTINCT source) FROM mc_play_rewards WHERE uuid = ? AND created_at >= ? AND source LIKE 'match:%'",
                r -> r.getInt(1), player.toString(), since);
        return n == null ? 0 : n;
    }

    /** What was paid for one source, oldest first. */
    public List<Paid> paid(String source, int limit) {
        return db.query("SELECT w.id, w.source, COALESCE(p.name, w.uuid), w.reward, w.created_at FROM mc_play_rewards w LEFT JOIN players p ON p.uuid = w.uuid"
                        + " WHERE w.source = ? ORDER BY w.id LIMIT ?",
                r -> new Paid(r.getLong(1), r.getString(2), r.getString(3), r.getString(4), r.getLong(5)), source, limit);
    }
}
