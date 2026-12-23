package com.mcserver.discordbot.game.jobs;

import com.mcserver.discordbot.db.Database;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Who has which job and their xp. Leaving a job keeps nothing; the xp row is deleted only by /jobs leave. Blocking. */
public class JobStore {

    public enum Status { OK, ALREADY, LIMIT, NOT_IN_JOB }

    public record TopEntry(UUID uuid, String name, long xp) { }

    private final Database db;

    public JobStore(Database db) {
        this.db = db;
    }

    public Map<String, Long> jobs(UUID uuid) {
        Map<String, Long> out = new LinkedHashMap<>();
        for (Object[] row : db.query("SELECT job, xp FROM mc_jobs WHERE uuid = ? ORDER BY joined_at", r -> new Object[]{r.getString(1), r.getLong(2)}, uuid.toString())) {
            out.put((String) row[0], (Long) row[1]);
        }
        return out;
    }

    public Status join(UUID uuid, String job, int max, long now) {
        Status[] out = new Status[1];
        db.transaction(() -> {
            Map<String, Long> have = jobs(uuid);
            if (have.containsKey(job)) out[0] = Status.ALREADY;
            else if (have.size() >= max) out[0] = Status.LIMIT;
            else {
                db.update("INSERT INTO mc_jobs(uuid, job, xp, joined_at) VALUES (?,?,0,?)", uuid.toString(), job, now);
                out[0] = Status.OK;
            }
        });
        return out[0];
    }

    /** Leaves a job; its xp is lost, as /jobs leave warns. */
    public Status leave(UUID uuid, String job) {
        return db.update("DELETE FROM mc_jobs WHERE uuid = ? AND job = ?", uuid.toString(), job) == 1 ? Status.OK : Status.NOT_IN_JOB;
    }

    /** Adds xp to a job the player still has; returns {before, after}, or null if they left it meanwhile. */
    public long[] addXp(UUID uuid, String job, long delta) {
        long[][] out = new long[1][];
        db.transaction(() -> {
            Long before = db.queryOne("SELECT xp FROM mc_jobs WHERE uuid = ? AND job = ?", r -> r.getLong(1), uuid.toString(), job);
            if (before == null) return;
            long after = Math.min(1_000_000_000_000L, before + Math.max(0, delta));
            db.update("UPDATE mc_jobs SET xp = ? WHERE uuid = ? AND job = ?", after, uuid.toString(), job);
            out[0] = new long[]{before, after};
        });
        return out[0];
    }

    public List<TopEntry> top(String job, int limit) {
        return db.query("SELECT j.uuid, COALESCE(p.name, j.uuid), j.xp FROM mc_jobs j LEFT JOIN players p ON p.uuid = j.uuid"
                        + " WHERE j.job = ? ORDER BY j.xp DESC, j.uuid LIMIT ?",
                r -> new TopEntry(UUID.fromString(r.getString(1)), r.getString(2), r.getLong(3)), job, Math.max(1, limit));
    }
}
