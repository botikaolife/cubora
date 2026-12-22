package com.mcserver.discordbot.game.ops;

import com.mcserver.discordbot.db.Database;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;

/** Trend points, totals per day, a few single values, and the signals staff look at. Blocking. */
public final class OpsStore {

    public record Point(long at, double tps, double mspt, int memory, int players) { }

    /** @param fresh players who came for the first time @param minutes how long the server ran that day */
    public record Day(String day, int players, int fresh, int peak, int messages, int minutes) { }

    /** @param status NOTE for something to know, OPEN until someone looked at it, then HANDLED or DISMISSED */
    public record Signal(long id, String kind, String subject, String text, String status, String decidedBy, String note, long at) {

        /** The staff member it is about, or "" when it is about something else. The subject starts with their name. */
        String about() {
            return List.of("ACCESS", "BURST", "MONEY").contains(kind) ? subject.split("[: ]", 2)[0] : "";
        }
    }

    private static final String SIGNAL = "SELECT id, kind, subject, text, status, decided_by, note, created_at FROM mc_signals";

    private final Database db;

    public OpsStore(Database db) {
        this.db = db;
    }

    // ---- values

    public String value(String key) {
        String v = db.queryOne("SELECT value FROM mc_ops_values WHERE key = ?", r -> r.getString(1), key);
        return v == null ? "" : v;
    }

    public void value(String key, String value) {
        db.update("INSERT INTO mc_ops_values(key, value) VALUES (?,?) ON CONFLICT(key) DO UPDATE SET value = excluded.value", key, value);
    }

    // ---- health

    public void point(Point p) {
        db.update("INSERT OR REPLACE INTO mc_health(at, tps, mspt, memory, players) VALUES (?,?,?,?,?)", p.at(), p.tps(), p.mspt(), p.memory(), p.players());
    }

    public List<Point> points(long since) {
        return db.query("SELECT at, tps, mspt, memory, players FROM mc_health WHERE at >= ? ORDER BY at",
                r -> new Point(r.getLong(1), r.getDouble(2), r.getDouble(3), r.getInt(4), r.getInt(5)), since);
    }

    public void day(Day d) {
        db.update("INSERT OR REPLACE INTO mc_health_days(day, players, fresh, peak, messages, minutes) VALUES (?,?,?,?,?,?)",
                d.day(), d.players(), d.fresh(), d.peak(), d.messages(), d.minutes());
    }

    /** The latest days, newest first. */
    public List<Day> days(int limit) {
        return db.query("SELECT day, players, fresh, peak, messages, minutes FROM mc_health_days ORDER BY day DESC LIMIT ?",
                r -> new Day(r.getString(1), r.getInt(2), r.getInt(3), r.getInt(4), r.getInt(5), r.getInt(6)), limit);
    }

    public void prune(long pointsBefore, String daysBefore, long notesBefore) {
        db.update("DELETE FROM mc_health WHERE at < ?", pointsBefore);
        db.update("DELETE FROM mc_health_days WHERE day < ?", daysBefore);
        db.update("DELETE FROM mc_signals WHERE status = 'NOTE' AND created_at < ?", notesBefore);
    }

    /** Punishments given on both sides since then, AutoMod included. */
    public int punishments(long since) {
        Integer n = db.queryOne("SELECT (SELECT COUNT(*) FROM mc_punishments WHERE created_at >= ?) + (SELECT COUNT(*) FROM mc_sanctions WHERE created_at >= ?)"
                + " + (SELECT COUNT(*) FROM mod_actions WHERE created_at >= ?)", r -> r.getInt(1), since, since, Instant.ofEpochSecond(since).toString());
        return n == null ? 0 : n;
    }

    // ---- signals

    /** Stores a signal, or returns null when the same one is still open or came up less than {@code quiet} seconds ago. */
    public Signal raise(String kind, String subject, String text, boolean review, long quiet, long now) {
        Signal[] out = new Signal[1];
        db.transaction(() -> {
            if (db.queryOne("SELECT 1 FROM mc_signals WHERE kind = ? AND subject = ? COLLATE NOCASE AND (status = 'OPEN' OR created_at > ?)", r -> 1, kind, subject, now - quiet) != null) return;
            db.update("INSERT INTO mc_signals(kind, subject, text, status, created_at) VALUES (?,?,?,?,?)", kind, subject, text, review ? "OPEN" : "NOTE", now);
            Long id = db.queryOne("SELECT last_insert_rowid()", r -> r.getLong(1));
            out[0] = new Signal(id == null ? 0 : id, kind, subject, text, review ? "OPEN" : "NOTE", "", "", now);
        });
        return out[0];
    }

    public Signal signal(long id) {
        return db.queryOne(SIGNAL + " WHERE id = ?", OpsStore::map, id);
    }

    /** Open signals, oldest first. */
    public List<Signal> open(int limit) {
        return db.query(SIGNAL + " WHERE status = 'OPEN' ORDER BY id LIMIT ?", OpsStore::map, limit);
    }

    /** Everything, newest first. */
    public List<Signal> recent(int limit) {
        return db.query(SIGNAL + " ORDER BY id DESC LIMIT ?", OpsStore::map, limit);
    }

    /** False when it was not open any more. */
    public boolean decide(long id, boolean handled, String by, String note, long now) {
        return db.update("UPDATE mc_signals SET status = ?, decided_by = ?, note = ?, decided_at = ? WHERE id = ? AND status = 'OPEN'",
                handled ? "HANDLED" : "DISMISSED", by, note, now, id) > 0;
    }

    public int count(String sql, Object... params) {
        Integer n = db.queryOne(sql, r -> r.getInt(1), params);
        return n == null ? 0 : n;
    }

    private static Signal map(ResultSet r) throws SQLException {
        return new Signal(r.getLong(1), r.getString(2), r.getString(3), r.getString(4), r.getString(5), r.getString(6), r.getString(7), r.getLong(8));
    }
}
