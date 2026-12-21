package com.mcserver.discordbot.settings;

import com.mcserver.discordbot.db.Database;

import java.util.HashMap;
import java.util.Map;

/** SQL for the {@code module_settings} table (migration v6). Only explicit overrides are stored. */
public class ModuleSettingsStore {

    private final Database db;

    public ModuleSettingsStore(Database db) {
        this.db = db;
    }

    public Map<String, String> loadAll() {
        Map<String, String> out = new HashMap<>();
        db.query("SELECT key, value FROM module_settings", row -> {
            out.put(row.getString(1), row.getString(2));
            return null;
        });
        return out;
    }

    public void put(String key, String value, String actor, long now) {
        db.update("INSERT INTO module_settings(key, value, updated_at, updated_by) VALUES (?,?,?,?)"
                        + " ON CONFLICT(key) DO UPDATE SET value = excluded.value,"
                        + " updated_at = excluded.updated_at, updated_by = excluded.updated_by",
                key, value, now, actor);
    }

    public void delete(String key) {
        db.update("DELETE FROM module_settings WHERE key = ?", key);
    }

    /** Who last changed this key, or null if it has no stored value. */
    public String updatedBy(String key) {
        return db.queryOne("SELECT updated_by FROM module_settings WHERE key = ?", row -> row.getString(1), key);
    }
}
