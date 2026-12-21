package com.mcserver.discordbot.settings;

import com.mcserver.discordbot.db.Database;

import java.util.HashMap;
import java.util.Map;

/** SQL for the {@code setup_state} table (migration v7): what the Minecraft {@code /setup} wizard has done. */
public class SetupStateStore {

    /** One stored value with who wrote it and when (epoch milliseconds). */
    public record Entry(String value, long updatedAt, String updatedBy) { }

    private final Database db;

    public SetupStateStore(Database db) {
        this.db = db;
    }

    public Map<String, Entry> loadAll() {
        Map<String, Entry> out = new HashMap<>();
        db.query("SELECT key, value, updated_at, updated_by FROM setup_state", row -> {
            out.put(row.getString(1), new Entry(row.getString(2), row.getLong(3), row.getString(4)));
            return null;
        });
        return out;
    }

    public void put(String key, String value, String actor, long now) {
        db.update("INSERT INTO setup_state(key, value, updated_at, updated_by) VALUES (?,?,?,?)"
                        + " ON CONFLICT(key) DO UPDATE SET value = excluded.value,"
                        + " updated_at = excluded.updated_at, updated_by = excluded.updated_by",
                key, value, now, actor);
    }

    public void delete(String key) {
        db.update("DELETE FROM setup_state WHERE key = ?", key);
    }
}
