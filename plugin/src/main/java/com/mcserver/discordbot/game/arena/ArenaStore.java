package com.mcserver.discordbot.game.arena;

import com.mcserver.discordbot.db.Database;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Arenas, played matches and each player's record. Blocking: database thread, or while a module starts. */
public final class ArenaStore {

    /** A finished match. {@code best} holds parkour times in milliseconds; {@code places} is as in {@link Standing}. */
    public record Played(String arena, GameKind game, long seconds, Long eventId, Map<UUID, String> names, List<List<UUID>> places, Map<UUID, Long> best) { }

    /** {@code best} is the fastest parkour time in milliseconds, 0 for none. */
    public record Stat(String name, GameKind game, long played, long won, long best) { }

    private final Database db;

    public ArenaStore(Database db) {
        this.db = db;
    }

    // ---- arenas

    public List<Arena> load() {
        List<Arena> out = new ArrayList<>();
        out.addAll(db.query("SELECT id, name, game, open, data FROM mc_arenas ORDER BY name",
                r -> Arena.read(r.getLong(1), r.getString(2), GameKind.valueOf(r.getString(3)), r.getInt(4) == 1, r.getString(5))));
        return out;
    }

    /** The new arena, or null when the name is taken. */
    public Arena create(String name, GameKind game, long now) {
        int n = db.update("INSERT INTO mc_arenas(name, game, data, created_at) VALUES (?,?,'',?) ON CONFLICT(name) DO NOTHING", name, game.name(), now);
        return n == 0 ? null : new Arena(db.queryOne("SELECT id FROM mc_arenas WHERE name = ?", r -> r.getLong(1), name), name, game);
    }

    public void save(long id, boolean open, String data) {
        db.update("UPDATE mc_arenas SET open = ?, data = ? WHERE id = ?", open, data, id);
    }

    public void delete(long id) {
        db.update("DELETE FROM mc_arenas WHERE id = ?", id);
    }

    /** Set while a match may have taken blocks out of the floor, so a crash is repaired at the next start. */
    public void dirty(long id, boolean dirty) {
        db.update("UPDATE mc_arenas SET dirty = ? WHERE id = ?", dirty, id);
    }

    public List<Long> dirty() {
        return db.query("SELECT id FROM mc_arenas WHERE dirty = 1", r -> r.getLong(1));
    }

    // ---- matches

    /** Stores a match and counts it for everyone in it. Returns its number. */
    public long record(Played m, long now) {
        long[] id = new long[1];
        List<UUID> winners = m.places().isEmpty() ? List.of() : m.places().get(0);
        String names = String.join(", ", winners.stream().map(u -> m.names().getOrDefault(u, "?")).toList());
        db.transaction(() -> {
            db.update("INSERT INTO mc_matches(arena, game, winners, players, seconds, event_id, created_at) VALUES (?,?,?,?,?,?,?)",
                    m.arena(), m.game().name(), names, m.names().size(), m.seconds(), m.eventId(), now);
            id[0] = db.queryOne("SELECT last_insert_rowid()", r -> r.getLong(1));
            for (Map.Entry<UUID, String> e : m.names().entrySet()) {
                int place = 0;
                for (int i = 0; i < m.places().size() && place == 0; i++) if (m.places().get(i).contains(e.getKey())) place = i + 1;
                db.update("INSERT INTO mc_match_players(match_id, uuid, name, place) VALUES (?,?,?,?)", id[0], e.getKey().toString(), e.getValue(), place);
                long best = m.best().getOrDefault(e.getKey(), 0L);
                db.update("INSERT INTO mc_game_stats(uuid, game, played, won, best) VALUES (?,?,1,?,?) ON CONFLICT(uuid, game) DO UPDATE SET"
                                + " played = played + 1, won = won + excluded.won,"
                                + " best = CASE WHEN excluded.best = 0 THEN best WHEN best = 0 THEN excluded.best ELSE MIN(best, excluded.best) END",
                        e.getKey().toString(), m.game().name(), place == 1, best);
            }
        });
        return id[0];
    }

    public List<Stat> stats(UUID uuid) {
        return db.query("SELECT game, played, won, best FROM mc_game_stats WHERE uuid = ? ORDER BY won DESC, played DESC",
                r -> new Stat("", GameKind.valueOf(r.getString(1)), r.getLong(2), r.getLong(3), r.getLong(4)), uuid.toString());
    }

    /** The best players of a game: most wins, or for parkour the fastest. */
    public List<Stat> top(GameKind game, int limit) {
        boolean time = game == GameKind.PARKOUR;
        return db.query("SELECT COALESCE(p.name, 'A player'), s.played, s.won, s.best FROM mc_game_stats s LEFT JOIN players p ON p.uuid = s.uuid WHERE s.game = ? AND "
                        + (time ? "s.best > 0 ORDER BY s.best, s.uuid" : "s.won > 0 ORDER BY s.won DESC, s.played, s.uuid") + " LIMIT ?",
                r -> new Stat(r.getString(1), game, r.getLong(2), r.getLong(3), r.getLong(4)), game.name(), limit);
    }
}
