package com.mcserver.discordbot.settings;

import com.mcserver.discordbot.db.Database;

import java.util.List;

/**
 * SQL for server profiles (migration v15): every saved revision, and what each apply changed so it can be undone.
 * Writes are rare (an owner editing profiles) and small, so like the settings store they run on the caller's thread.
 */
public class ProfileStore {

    public record Revision(String id, int revision, String body, String actor, long at) { }

    public record Apply(long id, String profile, int revision, String actor, long at) { }

    /** @param before the stored override before the apply, or null when there was none */
    public record Change(String key, String before, String after) { }

    private final Database db;

    public ProfileStore(Database db) {
        this.db = db;
    }

    /** The newest revision of every profile that is not deleted. */
    public List<Revision> latest() {
        return db.query("SELECT r.profile_id, r.revision, r.body, r.actor, r.created_at FROM mc_profile_revisions r"
                + " JOIN mc_profiles p ON p.id = r.profile_id AND p.revision = r.revision WHERE p.deleted = 0 ORDER BY r.profile_id", ProfileStore::read);
    }

    public List<Revision> revisions(String id) {
        return db.query("SELECT profile_id, revision, body, actor, created_at FROM mc_profile_revisions WHERE profile_id = ?"
                + " ORDER BY revision DESC LIMIT 20", ProfileStore::read, id);
    }

    public Revision revision(String id, int revision) {
        return db.queryOne("SELECT profile_id, revision, body, actor, created_at FROM mc_profile_revisions WHERE profile_id = ? AND revision = ?",
                ProfileStore::read, id, revision);
    }

    private static Revision read(java.sql.ResultSet r) throws java.sql.SQLException {
        return new Revision(r.getString(1), r.getInt(2), r.getString(3), r.getString(4), r.getLong(5));
    }

    /** Saves a new revision and makes it the current one; earlier revisions stay. Returns its number. */
    public int save(String id, String body, String actor, long now) {
        int[] out = new int[1];
        db.transaction(() -> {
            Integer last = db.queryOne("SELECT MAX(revision) FROM mc_profile_revisions WHERE profile_id = ?", r -> r.getInt(1), id);
            out[0] = (last == null ? 0 : last) + 1;
            db.update("INSERT INTO mc_profile_revisions(profile_id, revision, body, actor, created_at) VALUES (?,?,?,?,?)", id, out[0], body, actor, now);
            db.update("INSERT INTO mc_profiles(id, revision, deleted) VALUES (?,?,0) ON CONFLICT(id) DO UPDATE SET revision = excluded.revision, deleted = 0",
                    id, out[0]);
        });
        return out[0];
    }

    /** Hides a profile. Its revisions are kept, and saving the same id again continues the numbering. */
    public boolean delete(String id) {
        return db.update("UPDATE mc_profiles SET deleted = 1 WHERE id = ? AND deleted = 0", id) > 0;
    }

    public long recordApply(String profile, int revision, String actor, long now, List<Change> changes) {
        long[] out = new long[1];
        db.transaction(() -> {
            db.update("INSERT INTO mc_profile_applies(profile_id, revision, actor, applied_at) VALUES (?,?,?,?)", profile, revision, actor, now);
            out[0] = db.queryOne("SELECT last_insert_rowid()", r -> r.getLong(1));
            for (Change c : changes) {
                db.update("INSERT INTO mc_profile_changes(apply_id, key, before, after) VALUES (?,?,?,?)", out[0], c.key(), c.before(), c.after());
            }
        });
        return out[0];
    }

    /** The newest apply that was not undone, or null. */
    public Apply lastApply() {
        return db.queryOne("SELECT id, profile_id, revision, actor, applied_at FROM mc_profile_applies WHERE undone_at IS NULL ORDER BY id DESC LIMIT 1",
                r -> new Apply(r.getLong(1), r.getString(2), r.getInt(3), r.getString(4), r.getLong(5)));
    }

    public List<Change> changes(long applyId) {
        return db.query("SELECT key, before, after FROM mc_profile_changes WHERE apply_id = ?",
                r -> new Change(r.getString(1), r.getString(2), r.getString(3)), applyId);
    }

    public void markUndone(long applyId, long now) {
        db.update("UPDATE mc_profile_applies SET undone_at = ? WHERE id = ?", now, applyId);
    }
}
