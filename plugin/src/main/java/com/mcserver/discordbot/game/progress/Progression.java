package com.mcserver.discordbot.game.progress;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.economy.EconomyStore;
import com.mcserver.discordbot.game.util.Money;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.util.Tasks;
import com.mcserver.discordbot.settings.SettingsService;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Shared progression services used by every economy and progress module: counters and the achievements they unlock, season XP and
 * tier claims, crate keys, and granting a {@link RewardSpec}. Not a module: achievements and seasons are modules,
 * and the methods here do nothing for a module that is switched off.
 *
 * <p>All methods block: call them on the database thread, and <b>never inside another {@code db.transaction}</b>
 * unless the name ends in {@code Within} (SQLite here has no nested transactions).
 */
public class Progression {

    public record ClaimResult(boolean ok, String message) { }

    private final Plugin plugin;
    private final Database db;
    private final SettingsService settings;
    private final EconomyStore economy;
    private final DeliveryStore deliveries;
    private final Supplier<String> currency;
    private volatile java.util.function.BiConsumer<UUID, Achievements.Achievement> onUnlock = (player, a) -> { };

    /** Told about each unlocked achievement, on the database thread. */
    public void onUnlock(java.util.function.BiConsumer<UUID, Achievements.Achievement> to) {
        this.onUnlock = to;
    }

    public Progression(Plugin plugin, Database db, SettingsService settings, EconomyStore economy, DeliveryStore deliveries,
                       Supplier<String> currency) {
        this.plugin = plugin;
        this.db = db;
        this.settings = settings;
        this.economy = economy;
        this.deliveries = deliveries;
        this.currency = currency;
    }

    private static long now() {
        return Instant.now().getEpochSecond();
    }

    private boolean on(String module) {
        return settings != null && settings.isModuleEnabled(module);
    }

    // ---- counters and achievements

    public long counter(UUID uuid, String counter) {
        Long v = db.queryOne("SELECT value FROM mc_counters WHERE uuid = ? AND counter = ?", r -> r.getLong(1), uuid.toString(), counter);
        return v == null ? 0 : v;
    }

    /** Adds to a counter (always recorded, so achievements switched on later still count earlier progress). */
    public void add(UUID uuid, String counter, long delta) {
        if (delta <= 0) return;
        db.update("INSERT INTO mc_counters(uuid, counter, value) VALUES (?,?,?)"
                + " ON CONFLICT(uuid, counter) DO UPDATE SET value = value + excluded.value", uuid.toString(), counter, delta);
        unlock(uuid, counter, counter(uuid, counter));
    }

    /** Raises a counter to {@code value} if that is higher (streaks, levels). */
    public void best(UUID uuid, String counter, long value) {
        db.update("INSERT INTO mc_counters(uuid, counter, value) VALUES (?,?,?)"
                + " ON CONFLICT(uuid, counter) DO UPDATE SET value = MAX(value, excluded.value)", uuid.toString(), counter, value);
        unlock(uuid, counter, counter(uuid, counter));
    }

    private void unlock(UUID uuid, String counter, long value) {
        if (!on("achievements")) return;
        for (Achievements.Achievement a : Achievements.reached(counter, value)) {
            long reward = Achievements.reward(a, settings.getInt("achievements.reward-percent"));
            boolean[] unlocked = {false};
            db.transaction(() -> {
                int inserted = db.update("INSERT OR IGNORE INTO mc_achievements(uuid, id, unlocked_at) VALUES (?,?,?)", uuid.toString(), a.id(), now());
                if (inserted == 1) {
                    unlocked[0] = true;
                    if (reward > 0) economy.depositWithin(uuid, reward, "ACHIEVEMENT", "system", a.name());
                }
            });
            if (unlocked[0]) {
                onUnlock.accept(uuid, a);
                tell(uuid, "§6Achievement unlocked: §e" + a.name() + "§7 - " + a.description()
                        + (reward > 0 ? " §a+" + Money.format(reward, currency.get()) : ""));
            }
        }
    }

    public Set<String> unlocked(UUID uuid) {
        return Set.copyOf(db.query("SELECT id FROM mc_achievements WHERE uuid = ?", r -> r.getString(1), uuid.toString()));
    }

    // ---- seasons

    public String season() {
        return settings.get("seasons.season");
    }

    public void seasonXp(UUID uuid, long xp) {
        if (xp <= 0 || !on("seasons")) return;
        db.update("INSERT INTO mc_season_xp(season, uuid, xp) VALUES (?,?,?)"
                + " ON CONFLICT(season, uuid) DO UPDATE SET xp = MIN(xp + excluded.xp, 1000000000000)", season(), uuid.toString(), xp);
    }

    public long seasonXpOf(String season, UUID uuid) {
        Long v = db.queryOne("SELECT xp FROM mc_season_xp WHERE season = ? AND uuid = ?", r -> r.getLong(1), season, uuid.toString());
        return v == null ? 0 : v;
    }

    public Set<Integer> claimedTiers(String season, UUID uuid) {
        return Set.copyOf(db.query("SELECT tier FROM mc_season_claims WHERE season = ? AND uuid = ?", r -> r.getInt(1), season, uuid.toString()));
    }

    /** Claims every reached, unclaimed tier. Returns the rewards granted (empty when there was nothing to claim). */
    public List<String> claimTiers(String season, UUID uuid, List<SeasonTiers.Tier> tiers) {
        long xp = seasonXpOf(season, uuid);
        java.util.ArrayList<String> got = new java.util.ArrayList<>();
        for (SeasonTiers.Tier tier : tiers) {
            if (xp < tier.xp()) break;
            boolean[] claimed = {false};
            db.transaction(() -> {
                int inserted = db.update("INSERT OR IGNORE INTO mc_season_claims(season, uuid, tier, claimed_at) VALUES (?,?,?,?)",
                        season, uuid.toString(), tier.number(), now());
                if (inserted == 1) {
                    grantWithin(uuid, tier.reward(), "Season " + season + " tier " + tier.number(), now());
                    claimed[0] = true;
                }
            });
            if (claimed[0]) got.add("Tier " + tier.number() + ": " + tier.reward().describe(currency.get()));
        }
        if (!got.isEmpty()) add(uuid, Counters.SEASON_TIERS, got.size());
        return got;
    }

    public record SeasonEntry(UUID uuid, String name, long xp) { }

    public List<SeasonEntry> seasonTop(String season, int limit) {
        return db.query("SELECT s.uuid, COALESCE(p.name, s.uuid), s.xp FROM mc_season_xp s LEFT JOIN players p ON p.uuid = s.uuid"
                        + " WHERE s.season = ? ORDER BY s.xp DESC, s.uuid LIMIT ?",
                r -> new SeasonEntry(UUID.fromString(r.getString(1)), r.getString(2), r.getLong(3)), season, Math.max(1, limit));
    }

    // ---- crate keys

    public long keys(UUID uuid, String crate) {
        Long v = db.queryOne("SELECT count FROM mc_crate_keys WHERE uuid = ? AND crate = ?", r -> r.getLong(1), uuid.toString(), crate);
        return v == null ? 0 : v;
    }

    /** Plain statement: safe inside a caller's transaction. */
    public void addKeysWithin(UUID uuid, String crate, long n) {
        db.update("INSERT INTO mc_crate_keys(uuid, crate, count) VALUES (?,?,?)"
                + " ON CONFLICT(uuid, crate) DO UPDATE SET count = MIN(count + excluded.count, 1000000)", uuid.toString(), crate, n);
    }

    /** Takes one key; false when there is none. Plain statement: safe inside a caller's transaction. */
    public boolean useKeyWithin(UUID uuid, String crate) {
        return db.update("UPDATE mc_crate_keys SET count = count - 1 WHERE uuid = ? AND crate = ? AND count > 0", uuid.toString(), crate) == 1;
    }

    public record KeyCount(String crate, long count) { }

    public List<KeyCount> allKeys(UUID uuid) {
        return db.query("SELECT crate, count FROM mc_crate_keys WHERE uuid = ? AND count > 0 ORDER BY crate",
                r -> new KeyCount(r.getString(1), r.getLong(2)), uuid.toString());
    }

    // ---- rewards

    /**
     * Grants a reward inside the caller's transaction. Money that would overflow the balance is not lost: the whole
     * transaction fails (the caller's claim row is rolled back too), so the player can claim again later.
     */
    public void grantWithin(UUID uuid, RewardSpec reward, String source, long now) {
        switch (reward.type()) {
            case MONEY -> {
                EconomyStore.Result r = economy.depositWithin(uuid, reward.amount(), "REWARD", "system", source);
                if (!r.ok()) throw new IllegalStateException("balance is full");
            }
            case ITEM -> deliveries.add(uuid, DeliveryStore.plain(reward.target(), reward.amount()), source, now);
            case KEY -> addKeysWithin(uuid, reward.target(), reward.amount());
            case XP -> {
                if (on("seasons")) {
                    db.update("INSERT INTO mc_season_xp(season, uuid, xp) VALUES (?,?,?)"
                            + " ON CONFLICT(season, uuid) DO UPDATE SET xp = MIN(xp + excluded.xp, 1000000000000)", season(), uuid.toString(), reward.amount());
                }
            }
        }
    }

    // ---- messages

    /** Sends a message to the player if they are online. Any thread. */
    public void tell(UUID uuid, String message) {
        if (plugin == null) return; // tests
        Tasks.sync(plugin, () -> {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null) Msg.raw(p, message);
        });
    }
}
