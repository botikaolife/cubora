package com.mcserver.discordbot.game.mode;

import com.mcserver.discordbot.db.Database;

import java.util.List;
import java.util.UUID;

/**
 * Hearts and lives in SQLite: one amount per player, mode and season, plus a log of every change. Each method is one
 * transaction, so a kill, a gift or a revival either happens completely or not at all. Blocking: never call on the
 * main thread.
 */
public class LifeStore {

    public enum Mode { HEARTS, LIVES }

    /**
     * @param start        amount a new player gets
     * @param max          most a player can have
     * @param floor        lowest amount a loss can leave: 0 when running out eliminates, 1 when nothing would happen
     * @param regenSeconds seconds until one comes back (0 = never)
     */
    public record Rules(int start, int max, int floor, long regenSeconds) {
        public Rules {
            max = Math.max(1, max);
            start = Math.max(1, Math.min(start, max));
            floor = Math.max(0, Math.min(1, floor));
        }
    }

    public record Entry(UUID uuid, String name, int amount, int kills, long outAt, String outBy, long regenAt) {
        public boolean out() {
            return outAt > 0;
        }
    }

    public enum KillStatus { STOLEN, REPEATED }

    /** @param gained what the killer received; less than {@code lost} when they were already full */
    public record Kill(KillStatus status, Entry victim, Entry killer, int lost, int gained) { }

    public enum Status { OK, NOT_ENOUGH, FULL, NOT_OUT, UNKNOWN, OTHER_SEASON }

    public record Result(Status status, Entry actor, Entry target) {
        public boolean ok() {
            return status == Status.OK;
        }
    }

    private final Database db;

    public LifeStore(Database db) {
        this.db = db;
    }

    private Entry find(Mode mode, String season, UUID uuid) {
        return db.queryOne("SELECT uuid, name, amount, kills, COALESCE(out_at, 0), out_by, regen_at FROM mc_life_pools WHERE mode = ? AND season = ? AND uuid = ?",
                LifeStore::read, mode.name(), season, uuid.toString());
    }

    private static Entry read(java.sql.ResultSet r) throws java.sql.SQLException {
        return new Entry(UUID.fromString(r.getString(1)), r.getString(2), r.getInt(3), r.getInt(4), r.getLong(5), r.getString(6), r.getLong(7));
    }

    private void write(Mode mode, String season, Entry e) {
        db.update("INSERT INTO mc_life_pools(mode, season, uuid, name, amount, kills, out_at, out_by, regen_at) VALUES (?,?,?,?,?,?,?,?,?)"
                        + " ON CONFLICT(mode, season, uuid) DO UPDATE SET name = excluded.name, amount = excluded.amount, kills = excluded.kills,"
                        + " out_at = excluded.out_at, out_by = excluded.out_by, regen_at = excluded.regen_at",
                mode.name(), season, e.uuid().toString(), e.name(), e.amount(), e.kills(), e.out() ? e.outAt() : null, e.outBy(), e.regenAt());
    }

    private void log(Mode mode, String season, String reason, String actor, UUID target, int amount, long now) {
        db.update("INSERT INTO mc_life_log(mode, season, reason, actor, target, amount, created_at) VALUES (?,?,?,?,?,?,?)",
                mode.name(), season, reason, actor, target.toString(), amount, now);
    }

    /** What is stored with regeneration added, without writing. Null when the player has no entry this season. */
    public Entry peek(Mode mode, String season, UUID uuid, Rules rules, long now) {
        Entry e = find(mode, season, uuid);
        return e == null ? null : regenerate(e, rules, now);
    }

    static Entry regenerate(Entry e, Rules rules, long now) {
        if (rules.regenSeconds() <= 0 || e.amount() >= rules.max()) return e;
        long gained = Math.max(0, now - e.regenAt()) / rules.regenSeconds();
        if (gained == 0) return e;
        int amount = (int) Math.min(rules.max(), e.amount() + gained);
        return new Entry(e.uuid(), e.name(), amount, e.kills(), 0, "", e.regenAt() + gained * rules.regenSeconds());
    }

    /** Reads a player's entry, creating it with the starting amount; adds what has regenerated. */
    public Entry load(Mode mode, String season, UUID uuid, String name, Rules rules, long now) {
        Entry[] out = new Entry[1];
        db.transaction(() -> out[0] = open(mode, season, uuid, name, rules, now));
        return out[0];
    }

    private Entry open(Mode mode, String season, UUID uuid, String name, Rules rules, long now) {
        Entry stored = find(mode, season, uuid);
        Entry e = stored == null ? new Entry(uuid, name, rules.start(), 0, 0, "", now) : regenerate(stored, rules, now);
        if (name != null && !name.equals(e.name())) e = new Entry(uuid, name, e.amount(), e.kills(), e.outAt(), e.outBy(), e.regenAt());
        if (!e.equals(stored)) write(mode, season, e);
        return e;
    }

    private static Entry with(Entry e, int amount, String by, Rules rules, long now) {
        boolean out = amount <= 0;
        // The regeneration clock starts when the first one is lost, and keeps running after that.
        long regenAt = e.amount() >= rules.max() ? now : e.regenAt();
        return new Entry(e.uuid(), e.name(), Math.max(0, amount), e.kills(), out ? (e.out() ? e.outAt() : now) : 0, out ? by : "", regenAt);
    }

    /** A death that costs {@code amount} and gives it to nobody. */
    public Entry lose(Mode mode, String season, UUID uuid, String name, int amount, String by, String reason, Rules rules, long now) {
        Entry[] out = new Entry[1];
        db.transaction(() -> {
            Entry e = open(mode, season, uuid, name, rules, now);
            int left = Math.max(Math.min(rules.floor(), e.amount()), e.amount() - Math.max(0, amount));
            out[0] = with(e, left, by, rules, now);
            write(mode, season, out[0]);
            if (e.amount() != left) log(mode, season, reason, by, uuid, left - e.amount(), now);
        });
        return out[0];
    }

    /** A kill in hearts mode: moves up to {@code steal} hearts, unless the same pair met within {@code repeatSeconds}. */
    public Kill kill(String season, UUID killer, String killerName, UUID victim, String victimName, int steal, long repeatSeconds, Rules rules, long now) {
        Kill[] out = new Kill[1];
        db.transaction(() -> {
            Entry v = open(Mode.HEARTS, season, victim, victimName, rules, now);
            Entry k = open(Mode.HEARTS, season, killer, killerName, rules, now);
            Long last = db.queryOne("SELECT MAX(created_at) FROM mc_life_log WHERE mode = 'HEARTS' AND season = ? AND target = ? AND actor = ? AND reason = 'KILL'",
                    r -> r.getLong(1), season, victim.toString(), killer.toString());
            if (repeatSeconds > 0 && last != null && last > 0 && now - last < repeatSeconds) {
                out[0] = new Kill(KillStatus.REPEATED, v, k, 0, 0);
                return;
            }
            int left = Math.max(Math.min(rules.floor(), v.amount()), v.amount() - Math.max(0, steal));
            int lost = v.amount() - left;
            int gained = Math.max(0, Math.min(lost, rules.max() - k.amount()));
            Entry v2 = with(v, left, killerName, rules, now);
            Entry k2 = new Entry(k.uuid(), k.name(), k.amount() + gained, k.kills() + 1, k.outAt(), k.outBy(), k.regenAt());
            write(Mode.HEARTS, season, v2);
            write(Mode.HEARTS, season, k2);
            log(Mode.HEARTS, season, "KILL", killer.toString(), victim, -lost, now);
            out[0] = new Kill(KillStatus.STOLEN, v2, k2, lost, gained);
        });
        return out[0];
    }

    /**
     * Gives up {@code cost} of the actor's and adds {@code gain} to the target. The actor always keeps at least one.
     *
     * @param onlyIfOut true for a revival: refused when the target is not eliminated
     */
    public Result transfer(Mode mode, String season, UUID actor, String actorName, UUID target, int cost, int gain, boolean onlyIfOut, String reason,
                           Rules rules, long now) {
        Result[] out = new Result[1];
        db.transaction(() -> {
            Entry a = open(mode, season, actor, actorName, rules, now);
            Entry t = find(mode, season, target);
            if (t != null) t = regenerate(t, rules, now);
            if (t == null || actor.equals(target)) out[0] = new Result(Status.UNKNOWN, a, t);
            else if (onlyIfOut && !t.out()) out[0] = new Result(Status.NOT_OUT, a, t);
            else if (a.amount() - cost < 1) out[0] = new Result(Status.NOT_ENOUGH, a, t);
            else if (t.amount() + gain > rules.max() && !t.out()) out[0] = new Result(Status.FULL, a, t);
            else {
                Entry a2 = with(a, a.amount() - cost, "", rules, now);
                Entry t2 = with(t, Math.min(rules.max(), t.amount() + gain), "", rules, now);
                write(mode, season, a2);
                write(mode, season, t2);
                log(mode, season, reason, actor.toString(), target, gain, now);
                out[0] = new Result(Status.OK, a2, t2);
            }
        });
        return out[0];
    }

    /** Staff: sets an exact amount (0 eliminates). */
    public Entry set(Mode mode, String season, UUID uuid, String name, int amount, String actor, Rules rules, long now) {
        Entry[] out = new Entry[1];
        db.transaction(() -> {
            Entry e = open(mode, season, uuid, name, rules, now);
            int next = Math.max(0, Math.min(rules.max(), amount));
            out[0] = with(e, next, actor, rules, now);
            write(mode, season, out[0]);
            log(mode, season, "SET", actor, uuid, next - e.amount(), now);
        });
        return out[0];
    }

    /** Takes one heart and records the item that will stand for it. */
    public Result withdraw(String season, UUID uuid, String name, String itemId, Rules rules, long now) {
        Result[] out = new Result[1];
        db.transaction(() -> {
            Entry e = open(Mode.HEARTS, season, uuid, name, rules, now);
            if (e.amount() < 2) {
                out[0] = new Result(Status.NOT_ENOUGH, e, null);
                return;
            }
            Entry next = with(e, e.amount() - 1, "", rules, now);
            write(Mode.HEARTS, season, next);
            db.update("INSERT INTO mc_heart_items(id, season, made_by, created_at) VALUES (?,?,?,?)", itemId, season, uuid.toString(), now);
            log(Mode.HEARTS, season, "WITHDRAW", uuid.toString(), uuid, -1, now);
            out[0] = new Result(Status.OK, next, null);
        });
        return out[0];
    }

    /** Uses a heart item. Each works once and only in its own season. */
    public Result use(String season, String itemId, UUID uuid, String name, Rules rules, long now) {
        Result[] out = new Result[1];
        db.transaction(() -> {
            Entry e = open(Mode.HEARTS, season, uuid, name, rules, now);
            String made = db.queryOne("SELECT season FROM mc_heart_items WHERE id = ? AND used_at IS NULL", r -> r.getString(1), itemId);
            if (made == null) out[0] = new Result(Status.UNKNOWN, e, null);
            else if (!made.equals(season)) out[0] = new Result(Status.OTHER_SEASON, e, null);
            else if (e.amount() >= rules.max()) out[0] = new Result(Status.FULL, e, null);
            else {
                db.update("UPDATE mc_heart_items SET used_by = ?, used_at = ? WHERE id = ?", uuid.toString(), now, itemId);
                Entry next = with(e, e.amount() + 1, "", rules, now);
                write(Mode.HEARTS, season, next);
                log(Mode.HEARTS, season, "ITEM", uuid.toString(), uuid, 1, now);
                out[0] = new Result(Status.OK, next, null);
            }
        });
        return out[0];
    }

    public List<Entry> top(Mode mode, String season, int limit) {
        return db.query("SELECT uuid, name, amount, kills, COALESCE(out_at, 0), out_by, regen_at FROM mc_life_pools WHERE mode = ? AND season = ?"
                + " ORDER BY amount DESC, kills DESC, name LIMIT ?", LifeStore::read, mode.name(), season, limit);
    }

    public List<Entry> eliminated(Mode mode, String season, int limit) {
        return db.query("SELECT uuid, name, amount, kills, COALESCE(out_at, 0), out_by, regen_at FROM mc_life_pools WHERE mode = ? AND season = ?"
                + " AND out_at IS NOT NULL ORDER BY out_at DESC LIMIT ?", LifeStore::read, mode.name(), season, limit);
    }
}
