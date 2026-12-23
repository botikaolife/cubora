package com.mcserver.discordbot.game.custom;

import com.mcserver.discordbot.db.Database;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * What automations remember ({@code mc_auto_*}): pauses and next times, who already had a run, the history, and a few
 * single values. The definitions themselves are in files. Blocking.
 */
public final class AutoStore {

    /** @param paused why it is paused; empty when it is not */
    public record State(String paused, String spec, long nextAt, long lastAt, int fails) {
        static final State NEW = new State("", "", 0, 0, 0);
    }

    /** @param result DONE, FAILED, LIMITED, MISSED or STOPPED */
    public record Run(long id, String source, String cause, String player, String result, String detail, long at) { }

    private final Database db;

    public AutoStore(Database db) {
        this.db = db;
    }

    public Map<String, State> states() {
        Map<String, State> out = new HashMap<>();
        db.query("SELECT rule, paused, spec, next_at, last_at, fails FROM mc_auto_rules", r -> {
            out.put(r.getString(1), new State(r.getString(2), r.getString(3), r.getLong(4), r.getLong(5), r.getInt(6)));
            return null;
        });
        return out;
    }

    public void save(String rule, State s) {
        db.update("INSERT INTO mc_auto_rules(rule, paused, spec, next_at, last_at, fails) VALUES (?,?,?,?,?,?) ON CONFLICT(rule) DO UPDATE SET"
                + " paused = excluded.paused, spec = excluded.spec, next_at = excluded.next_at, last_at = excluded.last_at, fails = excluded.fails",
                rule, s.paused(), s.spec(), s.nextAt(), s.lastAt(), s.fails());
    }

    /** Forgets a deleted rule, so a new one with its name starts fresh. The history stays. */
    public void forget(String source) {
        db.transaction(() -> {
            if (source.startsWith("rule:")) db.update("DELETE FROM mc_auto_rules WHERE rule = ?", source.substring(5));
            db.update("DELETE FROM mc_auto_players WHERE source = ?", source);
        });
    }

    /**
     * Takes a player's turn, at most one at a time.
     *
     * @return 0 when it is theirs now, seconds to wait, or -1 when they had their only turn
     */
    public long claim(String source, String who, long cooldown, boolean once, long now) {
        long[] left = {0};
        db.transaction(() -> {
            Long last = db.queryOne("SELECT last_at FROM mc_auto_players WHERE source = ? AND uuid = ?", r -> r.getLong(1), source, who);
            if (last != null && once) left[0] = -1;
            else if (last != null && last + cooldown > now) left[0] = last + cooldown - now;
            else db.update("INSERT INTO mc_auto_players(source, uuid, last_at) VALUES (?,?,?) ON CONFLICT(source, uuid) DO UPDATE SET last_at = excluded.last_at", source, who, now);
        });
        return left[0];
    }

    /** Takes along who had a turn when a menu item moves to an empty slot. */
    public void move(String source, String to) {
        db.transaction(() -> {
            db.update("DELETE FROM mc_auto_players WHERE source = ?", to);
            db.update("UPDATE mc_auto_players SET source = ? WHERE source = ?", to, source);
        });
    }

    /** Gives a turn back, when nothing was done with it. {@code who} null gives back everyone's. */
    public int release(String source, String who) {
        return who == null ? db.update("DELETE FROM mc_auto_players WHERE source = ?", source)
                : db.update("DELETE FROM mc_auto_players WHERE source = ? AND uuid = ?", source, who);
    }

    public void log(String source, String cause, String player, String result, String detail, long at) {
        db.update("INSERT INTO mc_auto_runs(source, cause, player, result, detail, created_at) VALUES (?,?,?,?,?,?)", source, cause, player, result,
                detail.length() > 300 ? detail.substring(0, 300) : detail, at);
    }

    /** The latest runs, newest first; {@code source} null = of everything. */
    public List<Run> history(String source, int limit) {
        return db.query("SELECT id, source, cause, player, result, detail, created_at FROM mc_auto_runs WHERE ? IS NULL OR source = ? ORDER BY id DESC LIMIT ?",
                r -> new Run(r.getLong(1), r.getString(2), r.getString(3), r.getString(4), r.getString(5), r.getString(6), r.getLong(7)), source, source, limit);
    }

    public void prune(long before) {
        db.update("DELETE FROM mc_auto_runs WHERE created_at < ?", before);
    }

    public String value(String key) {
        String v = db.queryOne("SELECT value FROM mc_auto_values WHERE key = ?", r -> r.getString(1), key);
        return v == null ? "" : v;
    }

    public void value(String key, String value) {
        db.update("INSERT INTO mc_auto_values(key, value) VALUES (?,?) ON CONFLICT(key) DO UPDATE SET value = excluded.value", key, value);
    }

    /** The rank a player had when it was last looked at; null when it never was. */
    public String rank(UUID player) {
        return db.queryOne("SELECT value FROM mc_auto_values WHERE key = ?", r -> r.getString(1), "rank:" + player);
    }

    public void rank(UUID player, String rank) {
        value("rank:" + player, rank);
    }
}
