package com.mcserver.discordbot.cross;

import com.mcserver.discordbot.db.Database;

/**
 * How far a feed, notification source or sync has read ({@code mc_cursors}). A new cursor starts at the end, so
 * switching a feature on never posts old history. Blocking.
 */
public final class Cursors {

    /** Rows older than this are skipped, so a feature that was off for days does not flood anyone when it is back. */
    public static final long STALE_SECONDS = 3600;

    private final Database db;

    public Cursors(Database db) {
        this.db = db;
    }

    /** The stored position; stores and returns the current end of the table the first time. */
    public long get(String name, String maxSql) {
        Long value = db.queryOne("SELECT value FROM mc_cursors WHERE name = ?", r -> r.getLong(1), name);
        if (value != null) return value;
        Long end = db.queryOne(maxSql, r -> r.getLong(1));
        long start = end == null ? 0 : end;
        set(name, start);
        return start;
    }

    public void set(String name, long value) {
        db.update("INSERT INTO mc_cursors(name, value) VALUES (?, ?) ON CONFLICT(name) DO UPDATE SET value = excluded.value", name, value);
    }
}
