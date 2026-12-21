package com.mcserver.discordbot.pvp;

import com.mcserver.discordbot.db.Database;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Per-player PvP toggle. No row means the configured default ({@code pvp.default-enabled}, on unless changed).
 *
 * Reads for online players come from an in-memory cache, so the damage event on the
 * Bukkit main thread never touches the disk. Writes go through {@link Database#async}.
 */
public class PvpStore {

    private final Database db;
    private final boolean defaultEnabled;
    private final Map<UUID, Boolean> cache = new ConcurrentHashMap<>();

    public PvpStore(Database db) {
        this(db, true);
    }

    public PvpStore(Database db, boolean defaultEnabled) {
        this.db = db;
        this.defaultEnabled = defaultEnabled;
    }

    /** What a player with no stored choice gets. */
    public boolean defaultEnabled() {
        return defaultEnabled;
    }

    /** The player's choice, or the configured default if they never made one. Memory only, safe on any thread. */
    public boolean isEnabled(UUID uuid) {
        return cache.getOrDefault(uuid, defaultEnabled);
    }

    /** Loads the stored choice into the cache (disk read: call off the main thread). */
    public void load(UUID uuid) {
        Integer stored = db.queryOne("SELECT enabled FROM pvp WHERE uuid = ?", row -> row.getInt(1), uuid.toString());
        // putIfAbsent: a choice made while this load was queued is newer than what is on disk.
        if (stored != null) cache.putIfAbsent(uuid, stored != 0);
    }

    public void loadAsync(UUID uuid) {
        db.async(() -> load(uuid));
    }

    /** Forget a player who left, to keep the cache small. */
    public void unload(UUID uuid) {
        cache.remove(uuid);
    }

    /** Applies immediately and saves in the background. */
    public void setEnabled(UUID uuid, boolean enabled) {
        cache.put(uuid, enabled);
        db.async(() -> save(uuid, enabled));
    }

    /** Writes the choice to disk right now (blocking). */
    public void save(UUID uuid, boolean enabled) {
        db.update("INSERT INTO pvp(uuid, enabled) VALUES (?, ?)"
                        + " ON CONFLICT(uuid) DO UPDATE SET enabled = excluded.enabled",
                uuid.toString(), enabled);
    }
}
