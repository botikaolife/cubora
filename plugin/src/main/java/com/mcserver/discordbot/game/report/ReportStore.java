package com.mcserver.discordbot.game.report;

import com.mcserver.discordbot.db.Database;

import java.util.List;
import java.util.UUID;

/** Player reports in SQLite. Blocking: database thread only. Reports are closed, never deleted. */
public class ReportStore {

    public record Report(long id, UUID reporter, String reporterName, UUID target, String targetName, String reason,
                         String world, Integer x, Integer y, Integer z, String status, String assignee, String resolution,
                         long createdAt, long updatedAt) { }

    private static final String COLUMNS = "id, reporter_uuid, reporter_name, target_uuid, target_name, reason, world, x, y, z,"
            + " status, assignee, resolution, created_at, updated_at";

    private final Database db;

    public ReportStore(Database db) {
        this.db = db;
    }

    public long add(UUID reporter, String reporterName, UUID target, String targetName, String reason,
                    String world, Integer x, Integer y, Integer z, long now) {
        final long[] id = new long[1];
        db.transaction(() -> {
            db.update("INSERT INTO mc_reports(reporter_uuid, reporter_name, target_uuid, target_name, reason, world, x, y, z, status,"
                    + " created_at, updated_at) VALUES (?,?,?,?,?,?,?,?,?, 'OPEN', ?, ?)", reporter.toString(), reporterName,
                    target.toString(), targetName, reason, world, x, y, z, now, now);
            Long last = db.queryOne("SELECT last_insert_rowid()", r -> r.getLong(1));
            id[0] = last == null ? 0 : last;
        });
        return id[0];
    }

    /** Open and claimed reports, oldest first. */
    public List<Report> unresolved() {
        return db.query("SELECT " + COLUMNS + " FROM mc_reports WHERE status <> 'CLOSED' ORDER BY id LIMIT 30", ReportStore::map);
    }

    public Report get(long id) {
        return db.queryOne("SELECT " + COLUMNS + " FROM mc_reports WHERE id = ?", ReportStore::map, id);
    }

    public boolean claim(long id, String by, long now) {
        return db.update("UPDATE mc_reports SET status = 'CLAIMED', assignee = ?, updated_at = ? WHERE id = ? AND status <> 'CLOSED'",
                by, now, id) > 0;
    }

    public boolean close(long id, String by, String resolution, long now) {
        return db.update("UPDATE mc_reports SET status = 'CLOSED', assignee = COALESCE(assignee, ?), resolution = ?, updated_at = ?"
                + " WHERE id = ? AND status <> 'CLOSED'", by, resolution, now, id) > 0;
    }

    private static Report map(java.sql.ResultSet r) throws java.sql.SQLException {
        Integer x = r.getObject(8) == null ? null : r.getInt(8);
        Integer y = r.getObject(9) == null ? null : r.getInt(9);
        Integer z = r.getObject(10) == null ? null : r.getInt(10);
        return new Report(r.getLong(1), UUID.fromString(r.getString(2)), r.getString(3), UUID.fromString(r.getString(4)),
                r.getString(5), r.getString(6), r.getString(7), x, y, z, r.getString(11), r.getString(12), r.getString(13),
                r.getLong(14), r.getLong(15));
    }
}
