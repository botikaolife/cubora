package com.mcserver.discordbot.util;

import com.mcserver.discordbot.db.Database;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Chat-activity leveling backed by the {@code levels} table. XP is awarded per
 * message (see the {@code leveling} config section) with an in-memory per-user
 * cooldown so someone can't just spam-farm levels.
 *
 * Curve is the common "MEE6-style" one: totalXpForLevel(n) grows roughly
 * quadratically, so each level takes a bit longer than the last.
 */
public class LevelingStore {

    private final Database db;
    private final Map<String, Instant> lastMessageAt = new ConcurrentHashMap<>();

    public LevelingStore(Database db) {
        this.db = db;
    }

    public record LevelUpResult(long totalXp, int oldLevel, int newLevel) { }

    /**
     * Awards {@code amount} XP to the user if their per-user cooldown has
     * elapsed. Returns null if the message was on cooldown (no XP given).
     */
    public synchronized LevelUpResult addXpIfOffCooldown(String guildId, String userId, long amount, long cooldownSeconds) {
        String cooldownKey = guildId + ":" + userId;
        Instant now = Instant.now();
        Instant last = lastMessageAt.get(cooldownKey);
        if (last != null && now.isBefore(last.plusSeconds(cooldownSeconds))) {
            return null;
        }
        lastMessageAt.put(cooldownKey, now);

        long currentXp = getXp(guildId, userId);
        int oldLevel = levelFromXp(currentXp);
        long newXp = currentXp + amount;
        int newLevel = levelFromXp(newXp);

        db.update("INSERT INTO levels(guild_id, user_id, xp) VALUES (?, ?, ?)"
                        + " ON CONFLICT(guild_id, user_id) DO UPDATE SET xp = excluded.xp",
                guildId, userId, newXp);

        return new LevelUpResult(newXp, oldLevel, newLevel);
    }

    public long getXp(String guildId, String userId) {
        Long xp = db.queryOne("SELECT xp FROM levels WHERE guild_id = ? AND user_id = ?",
                row -> row.getLong(1), guildId, userId);
        return xp == null ? 0L : xp;
    }

    public int getLevel(String guildId, String userId) {
        return levelFromXp(getXp(guildId, userId));
    }

    /** Top {@code limit} users in the guild by XP, highest first. */
    public List<Map.Entry<String, Long>> getLeaderboard(String guildId, int limit) {
        return db.query("SELECT user_id, xp FROM levels WHERE guild_id = ? ORDER BY xp DESC, user_id LIMIT ?",
                row -> Map.entry(row.getString(1), row.getLong(2)), guildId, limit);
    }

    /** Total XP required to REACH a given level from zero. */
    public static long totalXpForLevel(int level) {
        if (level <= 0) return 0;
        return 5L * level * level + 50L * level + 100L;
    }

    public static int levelFromXp(long xp) {
        int level = 0;
        while (xp >= totalXpForLevel(level + 1)) {
            level++;
        }
        return level;
    }

    /** Kept for call-site compatibility: XP is written straight to the database, so there is nothing to flush. */
    public void flush() {
        // intentionally empty
    }
}
