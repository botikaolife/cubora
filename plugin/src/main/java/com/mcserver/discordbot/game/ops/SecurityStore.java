package com.mcserver.discordbot.game.ops;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.audit.AuditLog;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Staff access, ticked-off actions, scrambled addresses, and the questions behind the signals. Blocking. */
public final class SecurityStore {

    /** @param powers what they may do; empty when they lost it @param since when that last changed */
    public record Access(UUID uuid, String name, String powers, long since, long lastSeen, String reviewedPowers, String reviewedBy, long reviewedAt) {

        /** Why someone should look at it, or null. */
        String due(long now, long reviewDays, long inactiveDays) {
            if (powers.isEmpty()) return null;
            if (reviewedAt == 0) return "never looked at";
            if (!powers.equals(reviewedPowers)) return "changed since the last look";
            if (now - reviewedAt > reviewDays * 86_400) return "last looked at " + (now - reviewedAt) / 86_400 + " days ago";
            return now - lastSeen > inactiveDays * 86_400 && reviewedAt < lastSeen + inactiveDays * 86_400 ? "away for " + (now - lastSeen) / 86_400 + " days" : null;
        }
    }

    /** Something counted per person. */
    public record Count(String who, long count) { }

    private static final String ACCESS = "SELECT uuid, name, powers, since, last_seen, reviewed_powers, reviewed_by, reviewed_at FROM mc_staff_access";

    private final Database db;

    public SecurityStore(Database db) {
        this.db = db;
    }

    // ---- access

    /**
     * Notes what someone may do now.
     *
     * @return what they could do before when that changed ("" when nothing), or null when nothing changed
     */
    public String see(UUID uuid, String name, String powers, boolean seen, long now) {
        String[] before = new String[1];
        db.transaction(() -> {
            Access a = access(uuid);
            if (a == null) {
                if (powers.isEmpty()) return;
                db.update("INSERT INTO mc_staff_access(uuid, name, powers, since, last_seen) VALUES (?,?,?,?,?)", uuid.toString(), name, powers, now, seen ? now : 0);
                before[0] = "";
                return;
            }
            if (!a.powers().equals(powers)) before[0] = a.powers();
            db.update("UPDATE mc_staff_access SET name = ?, powers = ?, since = ?, last_seen = ? WHERE uuid = ?", name, powers, before[0] == null ? a.since() : now, seen ? now : a.lastSeen(), uuid.toString());
        });
        return before[0];
    }

    public Access access(UUID uuid) {
        return db.queryOne(ACCESS + " WHERE uuid = ?", SecurityStore::access, uuid.toString());
    }

    public Access access(String name) {
        return db.queryOne(ACCESS + " WHERE name = ? COLLATE NOCASE ORDER BY last_seen DESC", SecurityStore::access, name);
    }

    /** Everyone who has staff access now. */
    public List<Access> staff() {
        return db.query(ACCESS + " WHERE powers <> '' ORDER BY name COLLATE NOCASE", SecurityStore::access);
    }

    /** Ticks off exactly the access that was shown; false when it changed meanwhile. */
    public boolean reviewed(UUID uuid, String powers, String by, long now) {
        return db.update("UPDATE mc_staff_access SET reviewed_powers = powers, reviewed_by = ?, reviewed_at = ? WHERE uuid = ? AND powers = ?", by, now, uuid.toString(), powers) > 0;
    }

    private static Access access(ResultSet r) throws SQLException {
        return new Access(UUID.fromString(r.getString(1)), r.getString(2), r.getString(3), r.getLong(4), r.getLong(5), r.getString(6), r.getString(7), r.getLong(8));
    }

    // ---- actions

    /** Actions on the owner's list that nobody ticked off yet, newest first. What Minecord did by itself is left out. */
    public List<AuditLog.Entry> waiting(String sensitive, long since) {
        List<AuditLog.Entry> out = new ArrayList<>();
        db.query("SELECT id, actor, action, target, detail, created_at FROM mc_audit a WHERE created_at >= ? AND actor <> 'minecord' AND NOT EXISTS (SELECT 1 FROM mc_action_reviews v WHERE v.audit_id = a.id)"
                + " ORDER BY id DESC", r -> {
            if (StaffPowers.sensitive(r.getString(3), sensitive)) out.add(entry(r));
            return null;
        }, since);
        return out;
    }

    public AuditLog.Entry action(long id) {
        return db.queryOne("SELECT id, actor, action, target, detail, created_at FROM mc_audit WHERE id = ?", SecurityStore::entry, id);
    }

    /** False when someone did already. */
    public boolean tick(long id, String by, String note, long now) {
        return db.update("INSERT OR IGNORE INTO mc_action_reviews(audit_id, reviewer, note, created_at) VALUES (?,?,?,?)", id, by, note, now) > 0;
    }

    private static AuditLog.Entry entry(ResultSet r) throws SQLException {
        return new AuditLog.Entry(r.getLong(1), r.getString(2), r.getString(3), r.getString(4), r.getString(5), r.getLong(6));
    }

    // ---- what looks odd

    /** Staff who punished at least this often since then, on both sides. AutoMod is not a person. */
    public List<Count> busy(long since, long least) {
        return db.query("SELECT who, COUNT(*) FROM (SELECT actor_name AS who FROM mc_punishments WHERE created_at >= ? UNION ALL SELECT actor_name FROM mc_sanctions WHERE created_at >= ?"
                + " UNION ALL SELECT moderator FROM mod_actions WHERE created_at >= ? AND moderator <> 'AutoMod') GROUP BY who HAVING COUNT(*) >= ?", SecurityStore::count,
                since, since, Instant.ofEpochSecond(since).toString(), least);
    }

    /** Players whom at least this many different people reported since then. */
    public List<Count> reported(long since, long least) {
        return db.query("SELECT target_name, COUNT(DISTINCT reporter_uuid) FROM mc_reports WHERE created_at >= ? GROUP BY target_uuid HAVING COUNT(DISTINCT reporter_uuid) >= ?",
                SecurityStore::count, since, least);
    }

    /** Staff who gave out at least this much money since then, in cents. */
    public List<Count> generous(long since, long least) {
        return db.query("SELECT COALESCE(p.name, l.actor), SUM(l.amount) FROM eco_log l LEFT JOIN players p ON p.uuid = l.actor"
                + " WHERE l.created_at >= ? AND l.type IN ('ADMIN_GIVE', 'SET') AND l.to_uuid <> '' GROUP BY l.actor HAVING SUM(l.amount) >= ?", SecurityStore::count, since, least);
    }

    private static Count count(ResultSet r) throws SQLException {
        return new Count(r.getString(1), r.getLong(2));
    }

    // ---- addresses

    /** Remembers the mark and names the banned players who have it too. */
    public List<String> sharedWithBanned(String mark, UUID uuid, long now) {
        List<String> out = new ArrayList<>();
        db.transaction(() -> {
            db.update("INSERT INTO mc_address_marks(mark, uuid, seen_at) VALUES (?,?,?) ON CONFLICT(mark, uuid) DO UPDATE SET seen_at = excluded.seen_at", mark, uuid.toString(), now);
            out.addAll(db.query("SELECT DISTINCT s.target_name FROM mc_address_marks m JOIN mc_sanctions s ON s.target_uuid = m.uuid WHERE m.mark = ? AND m.uuid <> ?"
                    + " AND s.kind = 'BAN' AND s.revoked_at IS NULL AND (s.expires_at IS NULL OR s.expires_at > ?)", r -> r.getString(1), mark, uuid.toString(), now));
        });
        return out;
    }

    public void forgetAddresses(long before) {
        db.update("DELETE FROM mc_address_marks WHERE seen_at < ?", before);
    }
}
