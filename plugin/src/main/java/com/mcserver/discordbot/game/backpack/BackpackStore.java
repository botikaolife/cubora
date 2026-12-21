package com.mcserver.discordbot.game.backpack;

import com.mcserver.discordbot.db.Database;

import java.util.UUID;

/** Backpack contents, one encoded row per player. Blocking: database thread only. */
public class BackpackStore {

    private final Database db;

    public BackpackStore(Database db) {
        this.db = db;
    }

    public String load(UUID uuid) {
        return db.queryOne("SELECT items FROM mc_backpacks WHERE uuid = ?", r -> r.getString(1), uuid.toString());
    }

    public void save(UUID uuid, String items, long now) {
        db.update("INSERT INTO mc_backpacks(uuid, items, updated_at) VALUES (?,?,?)"
                + " ON CONFLICT(uuid) DO UPDATE SET items = excluded.items, updated_at = excluded.updated_at", uuid.toString(), items, now);
    }
}
