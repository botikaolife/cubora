package com.mcserver.discordbot.game.util;

import com.mcserver.discordbot.db.Database;

import java.util.UUID;

/** Name <-> UUID lookups for players who may be offline, from the {@code players} table (last known name). */
public final class PlayerDirectory {

    public record Known(UUID uuid, String name) { }

    private final Database db;

    public PlayerDirectory(Database db) {
        this.db = db;
    }

    /** Blocking disk read - never call on the main thread. Case-insensitive; null if the name was never seen. */
    public Known find(String name) {
        return db.queryOne("SELECT uuid, name FROM players WHERE name = ? COLLATE NOCASE ORDER BY updated_at DESC LIMIT 1",
                row -> new Known(UUID.fromString(row.getString(1)), row.getString(2)), name);
    }

    /** Last known name, or the UUID text if the player was never recorded. Blocking. */
    public String nameOf(UUID uuid) {
        String name = db.queryOne("SELECT name FROM players WHERE uuid = ?", row -> row.getString(1), uuid.toString());
        return name != null ? name : uuid.toString();
    }
}
