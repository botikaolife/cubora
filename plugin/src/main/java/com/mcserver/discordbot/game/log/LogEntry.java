package com.mcserver.discordbot.game.log;

import java.util.Objects;
import java.util.UUID;

/**
 * One activity log row. Immutable. Rows are never edited; they are only removed when they pass the retention age.
 *
 * @param id        database id, 0 before it is stored
 * @param detail    cleaned text (see {@link LogRules#cleanDetail}), may be empty (a join has nothing to add)
 * @param world     world name, null when the event has no place
 * @param createdAt epoch seconds
 */
public record LogEntry(long id, LogKind kind, UUID player, String playerName, String detail,
                       String world, int x, int y, int z, long createdAt) {

    public LogEntry {
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(player, "player");
        Objects.requireNonNull(detail, "detail");
        if (playerName == null || playerName.isBlank()) throw new IllegalArgumentException("player name is missing");
        if (detail.length() > LogRules.MAX_DETAIL) throw new IllegalArgumentException("detail is longer than " + LogRules.MAX_DETAIL);
        if (world != null && world.isBlank()) throw new IllegalArgumentException("world is blank");
        if (createdAt < 0) throw new IllegalArgumentException("time is negative");
    }

    public boolean hasPlace() {
        return world != null;
    }
}
