package com.mcserver.discordbot.game.teleport;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.SavedLocation;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Server warps and the server spawn. Both are tiny, so everything is kept in memory after one
 * load at startup and written through {@link Database#async}.
 */
public class WarpStore {

    public record Warp(String name, SavedLocation location, String icon, String createdBy) { }

    private static final String SPAWN_KEY = "spawn";

    private final Database db;
    private final Map<String, Warp> warps = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
    private SavedLocation spawn;

    public WarpStore(Database db) {
        this.db = db;
    }

    /** Reads everything from disk (startup, off the main thread is fine but not required). */
    public synchronized void load() {
        warps.clear();
        db.query("SELECT name, world, x, y, z, yaw, pitch, icon, created_by FROM warps", row -> {
            warps.put(row.getString(1), new Warp(row.getString(1), new SavedLocation(row.getString(2), row.getDouble(3),
                    row.getDouble(4), row.getDouble(5), (float) row.getDouble(6), (float) row.getDouble(7)),
                    row.getString(8), row.getString(9)));
            return null;
        });
        spawn = db.queryOne("SELECT world, x, y, z, yaw, pitch FROM server_locations WHERE key = ?",
                row -> new SavedLocation(row.getString(1), row.getDouble(2), row.getDouble(3), row.getDouble(4),
                        (float) row.getDouble(5), (float) row.getDouble(6)), SPAWN_KEY);
    }

    public synchronized List<Warp> all() {
        return new ArrayList<>(warps.values());
    }

    public synchronized Warp get(String name) {
        return warps.get(name);
    }

    public synchronized int count() {
        return warps.size();
    }

    /** Creates a warp, or moves an existing one (keeping its icon and original creator). */
    public synchronized void set(String name, SavedLocation where, String createdBy) {
        Warp existing = warps.get(name);
        String key = existing != null ? existing.name() : name;
        String icon = existing != null ? existing.icon() : "";
        String creator = existing != null ? existing.createdBy() : createdBy;
        warps.remove(key);
        warps.put(key, new Warp(key, where, icon, creator));
        long now = Instant.now().getEpochSecond();
        db.async(() -> db.update("INSERT INTO warps(name, world, x, y, z, yaw, pitch, icon, created_by, created_at) VALUES (?,?,?,?,?,?,?,?,?,?)"
                        + " ON CONFLICT(name) DO UPDATE SET world=excluded.world, x=excluded.x, y=excluded.y, z=excluded.z,"
                        + " yaw=excluded.yaw, pitch=excluded.pitch",
                key, where.world(), where.x(), where.y(), where.z(), where.yaw(), where.pitch(), icon, creator, now));
    }

    public synchronized boolean delete(String name) {
        Warp removed = warps.remove(name);
        if (removed == null) return false;
        db.async(() -> db.update("DELETE FROM warps WHERE name = ? COLLATE NOCASE", removed.name()));
        return true;
    }

    public synchronized boolean setIcon(String name, String materialName) {
        Warp existing = warps.get(name);
        if (existing == null) return false;
        warps.put(existing.name(), new Warp(existing.name(), existing.location(), materialName, existing.createdBy()));
        db.async(() -> db.update("UPDATE warps SET icon = ? WHERE name = ? COLLATE NOCASE", materialName, existing.name()));
        return true;
    }

    public synchronized SavedLocation spawn() {
        return spawn;
    }

    public synchronized void setSpawn(SavedLocation where) {
        spawn = where;
        db.async(() -> db.update("INSERT INTO server_locations(key, world, x, y, z, yaw, pitch) VALUES (?,?,?,?,?,?,?)"
                        + " ON CONFLICT(key) DO UPDATE SET world=excluded.world, x=excluded.x, y=excluded.y, z=excluded.z,"
                        + " yaw=excluded.yaw, pitch=excluded.pitch",
                SPAWN_KEY, where.world(), where.x(), where.y(), where.z(), where.yaw(), where.pitch()));
    }
}
