package com.mcserver.discordbot.game.gameevent;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.gameevent.GameEvent.Entry;
import com.mcserver.discordbot.game.gameevent.GameEvent.Repeat;
import com.mcserver.discordbot.game.gameevent.GameEvent.Status;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

/** Events and who takes part ({@code mc_game_events}, {@code mc_game_event_entries}). Blocking. Also read by the Discord side. */
public final class EventStore {

    private static final String COLUMNS = "id, type, title, status, starts_at, minutes, repeat, options, prizes, created_by, ended_at, result";

    private final Database db;
    private final Predicate<String> isItem;

    /** @param isItem whether a name is an item of this server version */
    public EventStore(Database db, Predicate<String> isItem) {
        this.db = db;
        this.isItem = isItem;
    }

    public GameEvent create(EventType type, String title, long startsAt, String createdBy, long now) {
        long[] id = new long[1];
        db.transaction(() -> {
            db.update("INSERT INTO mc_game_events(type, title, status, starts_at, minutes, created_by, created_at) VALUES (?,?,'SCHEDULED',?,?,?,?)",
                    type.name(), title, startsAt, type.minutes, createdBy, now);
            id[0] = db.queryOne("SELECT last_insert_rowid()", r -> r.getLong(1));
        });
        return new GameEvent(id[0], type, title, startsAt, createdBy);
    }

    /** The next round of a repeated event: the same settings and rewards, nobody signed up. */
    public GameEvent again(GameEvent e, long startsAt, long now) {
        GameEvent next = create(e.type, e.title, startsAt, e.createdBy, now);
        next.minutes = e.minutes;
        next.repeat = e.repeat;
        next.options.putAll(e.options);
        next.prizes.addAll(e.prizes);
        save(next.id, row(next));
        return next;
    }

    /** What {@link #save} writes, taken on the main thread so the database thread sees one moment. */
    public static Object[] row(GameEvent e) {
        return new Object[] {e.title, e.status.name(), e.startsAt, e.minutes, e.repeat.name(), e.writeOptions(), e.writePrizes(), e.endedAt, e.result, e.id};
    }

    public void save(long id, Object[] row) {
        db.update("UPDATE mc_game_events SET title = ?, status = ?, starts_at = ?, minutes = ?, repeat = ?, options = ?, prizes = ?, ended_at = ?, result = ? WHERE id = ?", row);
    }

    public void saveEntries(long id, Map<UUID, Entry> rows, long now) {
        db.transaction(() -> rows.forEach((u, e) -> db.update("INSERT INTO mc_game_event_entries(event_id, uuid, name, score, joined_at) VALUES (?,?,?,?,?)"
                + " ON CONFLICT(event_id, uuid) DO UPDATE SET name = excluded.name, score = excluded.score", id, u.toString(), e.name, e.score, now)));
    }

    public void removeEntry(long id, UUID player) {
        db.update("DELETE FROM mc_game_event_entries WHERE event_id = ? AND uuid = ?", id, player.toString());
    }

    private GameEvent map(ResultSet r) throws SQLException {
        GameEvent e = new GameEvent(r.getLong(1), EventType.valueOf(r.getString(2)), r.getString(3), r.getLong(5), r.getString(10));
        e.status = Status.valueOf(r.getString(4));
        e.minutes = r.getInt(6);
        e.repeat = Repeat.valueOf(r.getString(7));
        e.readOptions(r.getString(8));
        e.readPrizes(r.getString(9), isItem);
        e.endedAt = r.getLong(11);
        e.result = r.getString(12);
        return e;
    }

    private List<GameEvent> filled(List<GameEvent> events) {
        for (GameEvent e : events) {
            db.query("SELECT uuid, name, score FROM mc_game_event_entries WHERE event_id = ? ORDER BY joined_at, rowid", r -> {
                e.entries.put(UUID.fromString(r.getString(1)), new Entry(r.getString(2), r.getLong(3)));
                return null;
            }, e.id);
        }
        return events;
    }

    /** Planned and running events with everyone in them, soonest first. */
    public List<GameEvent> open() {
        return filled(db.query("SELECT " + COLUMNS + " FROM mc_game_events WHERE status IN ('SCHEDULED','RUNNING') ORDER BY starts_at, id", this::map));
    }

    public GameEvent find(long id) {
        List<GameEvent> found = filled(db.query("SELECT " + COLUMNS + " FROM mc_game_events WHERE id = ?", this::map, id));
        return found.isEmpty() ? null : found.get(0);
    }

    /** The latest events that are over, newest first. */
    public List<GameEvent> past(int limit) {
        return filled(db.query("SELECT " + COLUMNS + " FROM mc_game_events WHERE status IN ('DONE','CANCELLED') ORDER BY ended_at DESC, id DESC LIMIT ?", this::map, limit));
    }

    /** Copies of the entries that changed since the last call. Main thread. */
    public static Map<UUID, Entry> changed(GameEvent e) {
        Map<UUID, Entry> out = new LinkedHashMap<>();
        e.entries.forEach((u, entry) -> {
            if (!entry.changed) return;
            entry.changed = false;
            out.put(u, new Entry(entry.name, entry.score));
        });
        return out;
    }
}
