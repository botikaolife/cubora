package com.mcserver.discordbot.game.audit;

import com.mcserver.discordbot.db.Database;

import java.util.List;
import java.util.function.LongSupplier;

/**
 * The staff audit trail: one row per sensitive action (bans, kicks, rollbacks, maintenance, whitelist decisions,
 * claim removals by staff ...). Shared by every module; it is not a module itself, so a module being switched off
 * never hides what was done while it was on. Rows stay unless the owner sets a
 * limit in the privacy module ({@code privacy.keep-audit-days}).
 */
public class AuditLog {

    public static final int MAX_DETAIL = 200;

    public record Entry(long id, String actor, String action, String target, String detail, long createdAt) { }

    private final Database db;
    private final LongSupplier clock;

    public AuditLog(Database db) {
        this(db, () -> java.time.Instant.now().getEpochSecond());
    }

    public AuditLog(Database db, LongSupplier clock) {
        this.db = db;
        this.clock = clock;
    }

    /** Queues one row on the database thread. Never throws to the caller. */
    public void record(String actor, String action, String target, String detail) {
        long now = clock.getAsLong();
        db.async(() -> write(actor, action, target, detail, now));
    }

    /** Blocking write, for callers already on the database thread and for tests. */
    public void write(String actor, String action, String target, String detail, long at) {
        db.update("INSERT INTO mc_audit(actor, action, target, detail, created_at) VALUES (?,?,?,?,?)",
                clean(actor, 64, "unknown"), clean(action, 64, "unknown"), clean(target, 64, ""), clean(detail, MAX_DETAIL, ""), at);
    }

    /** Newest first. {@code target} null = every row. Blocking. */
    public List<Entry> recent(String target, int limit) {
        int n = Math.max(1, Math.min(100, limit));
        if (target == null) {
            return db.query("SELECT id, actor, action, target, detail, created_at FROM mc_audit ORDER BY id DESC LIMIT ?", AuditLog::map, n);
        }
        return db.query("SELECT id, actor, action, target, detail, created_at FROM mc_audit WHERE target = ? COLLATE NOCASE"
                + " OR actor = ? COLLATE NOCASE ORDER BY id DESC LIMIT ?", AuditLog::map, target, target, n);
    }

    private static Entry map(java.sql.ResultSet r) throws java.sql.SQLException {
        return new Entry(r.getLong(1), r.getString(2), r.getString(3), r.getString(4), r.getString(5), r.getLong(6));
    }

    static String clean(String raw, int max, String fallback) {
        if (raw == null || raw.isBlank()) return fallback;
        String s = raw.replaceAll("[\\p{Cntrl}]", " ").strip();
        return s.length() > max ? s.substring(0, max) : s;
    }
}
