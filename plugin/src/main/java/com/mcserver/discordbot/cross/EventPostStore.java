package com.mcserver.discordbot.cross;

import com.mcserver.discordbot.db.Database;

import java.util.List;

/** The Discord message of each open Minecraft event ({@code dc_event_posts}). A row goes away with the result. Blocking. */
public final class EventPostStore {

    /** @param shown what the message says now, so it is only edited when something changed */
    public record Post(String guildId, long eventId, String channelId, String messageId, String shown) { }

    private final Database db;

    public EventPostStore(Database db) {
        this.db = db;
    }

    public List<Post> posts(String guildId) {
        return db.query("SELECT guild_id, event_id, channel_id, message_id, shown FROM dc_event_posts WHERE guild_id = ? ORDER BY event_id",
                r -> new Post(r.getString(1), r.getLong(2), r.getString(3), r.getString(4), r.getString(5)), guildId);
    }

    public void save(Post p) {
        db.update("INSERT INTO dc_event_posts(guild_id, event_id, channel_id, message_id, shown) VALUES (?,?,?,?,?) ON CONFLICT(guild_id, event_id)"
                + " DO UPDATE SET channel_id = excluded.channel_id, message_id = excluded.message_id, shown = excluded.shown",
                p.guildId(), p.eventId(), p.channelId(), p.messageId(), p.shown());
    }

    public void remove(String guildId, long eventId) {
        db.update("DELETE FROM dc_event_posts WHERE guild_id = ? AND event_id = ?", guildId, eventId);
    }
}
