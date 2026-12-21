package com.mcserver.discordbot.guild.events;

import com.mcserver.discordbot.db.Database;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Scheduled community events and RSVPs ({@code dc_events}, {@code dc_event_rsvps}). */
public class EventStore {

    public enum Answer { GOING, MAYBE, NO }

    public record Event(long id, String guildId, String channelId, String messageId, String hostId, String title,
                        String description, long startsAt, boolean reminded, String status) {
        public boolean scheduled() { return "SCHEDULED".equals(status); }
    }

    private static final String COLUMNS = "id, guild_id, channel_id, message_id, host_id, title, description, starts_at, reminded, status";

    private final Database db;

    public EventStore(Database db) {
        this.db = db;
    }

    public long create(String guildId, String channelId, String hostId, String title, String description, long startsAt) {
        long[] id = new long[1];
        db.transaction(() -> {
            db.update("INSERT INTO dc_events(guild_id, channel_id, host_id, title, description, starts_at, status)"
                    + " VALUES (?, ?, ?, ?, ?, ?, 'SCHEDULED')", guildId, channelId, hostId, title, description, startsAt);
            id[0] = db.queryOne("SELECT last_insert_rowid()", r -> r.getLong(1));
        });
        return id[0];
    }

    public void setMessage(long id, String messageId) {
        db.update("UPDATE dc_events SET message_id = ? WHERE id = ?", messageId, id);
    }

    public Event find(String guildId, long id) {
        return db.queryOne("SELECT " + COLUMNS + " FROM dc_events WHERE guild_id = ? AND id = ?", EventStore::map, guildId, id);
    }

    public Event find(long id) {
        return db.queryOne("SELECT " + COLUMNS + " FROM dc_events WHERE id = ?", EventStore::map, id);
    }

    /** Scheduled events of every server starting in the window. */
    public List<Event> startingBetween(long from, long to) {
        return db.query("SELECT " + COLUMNS + " FROM dc_events WHERE status = 'SCHEDULED' AND starts_at > ? AND starts_at <= ? ORDER BY starts_at LIMIT 50",
                EventStore::map, from, to);
    }

    public List<Event> upcoming(String guildId, long now) {
        return db.query("SELECT " + COLUMNS + " FROM dc_events WHERE guild_id = ? AND status = 'SCHEDULED' AND starts_at > ? ORDER BY starts_at LIMIT 20",
                EventStore::map, guildId, now);
    }

    /** Scheduled events whose reminder is due and not yet sent. */
    public List<Event> dueReminders(long now, long leadSeconds) {
        return db.query("SELECT " + COLUMNS + " FROM dc_events WHERE status = 'SCHEDULED' AND reminded = 0 AND starts_at - ? <= ? AND starts_at > ?",
                EventStore::map, leadSeconds, now, now - 3600);
    }

    /** Marks the reminder as sent once; false when another run already did. */
    public boolean markReminded(long id) {
        return db.update("UPDATE dc_events SET reminded = 1 WHERE id = ? AND reminded = 0", id) > 0;
    }

    public boolean cancel(long id) {
        return db.update("UPDATE dc_events SET status = 'CANCELLED' WHERE id = ? AND status = 'SCHEDULED'", id) > 0;
    }

    public void rsvp(long eventId, String userId, Answer answer) {
        db.update("INSERT INTO dc_event_rsvps(event_id, user_id, answer) VALUES (?, ?, ?)"
                + " ON CONFLICT(event_id, user_id) DO UPDATE SET answer = excluded.answer", eventId, userId, answer.name());
    }

    public List<String> withAnswer(long eventId, Answer answer) {
        return db.query("SELECT user_id FROM dc_event_rsvps WHERE event_id = ? AND answer = ?", r -> r.getString(1), eventId, answer.name());
    }

    public Map<Answer, Integer> counts(long eventId) {
        Map<Answer, Integer> out = new LinkedHashMap<>();
        for (Answer a : Answer.values()) out.put(a, 0);
        db.query("SELECT answer, COUNT(*) FROM dc_event_rsvps WHERE event_id = ? GROUP BY answer", r -> {
            out.put(Answer.valueOf(r.getString(1)), r.getInt(2));
            return null;
        }, eventId);
        return out;
    }

    private static Event map(ResultSet r) throws SQLException {
        return new Event(r.getLong(1), r.getString(2), r.getString(3), r.getString(4), r.getString(5), r.getString(6),
                r.getString(7), r.getLong(8), r.getInt(9) == 1, r.getString(10));
    }
}
