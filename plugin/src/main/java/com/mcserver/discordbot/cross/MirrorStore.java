package com.mcserver.discordbot.cross;

import com.mcserver.discordbot.db.Database;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;

/**
 * Punishments copied to the other side ({@code dc_mod_mirrors}). A row ties one Minecraft case to one Discord server,
 * which stops a copy from being copied back and limits lifting to what the sync itself placed. Blocking.
 */
public final class MirrorStore {

    public record Mirror(long id, boolean fromMinecraft, String kind, String guildId, String discordId, UUID uuid, long mcCase) { }

    /** A Minecraft ban or mute, as the sync reads it. */
    public record McCase(long id, UUID target, String targetName, UUID actor, String actorName, String reason, long createdAt, Long expiresAt) { }

    private static final String COLUMNS = "id, origin, kind, guild_id, discord_id, uuid, mc_case";

    private final Database db;

    public MirrorStore(Database db) {
        this.db = db;
    }

    private static String table(String kind) {
        return kind.equals("BAN") ? "mc_sanctions" : "mc_punishments";
    }

    public List<McCase> after(String kind, long cursor) {
        return db.query("SELECT id, target_uuid, target_name, actor_uuid, actor_name, reason, created_at, expires_at FROM " + table(kind)
                + " WHERE id > ? AND kind = ? ORDER BY id LIMIT 50", r -> {
                    long expires = r.getLong(8);
                    Long end = r.wasNull() ? null : expires;
                    String actor = r.getString(4);
                    return new McCase(r.getLong(1), UUID.fromString(r.getString(2)), r.getString(3), actor == null ? null : UUID.fromString(actor),
                            r.getString(5), r.getString(6), r.getLong(7), end);
                }, cursor, kind);
    }

    /** True when the case still counts at {@code now}. */
    public boolean active(String kind, long id, long now) {
        return db.queryOne("SELECT 1 FROM " + table(kind) + " WHERE id = ? AND revoked_at IS NULL AND (expires_at IS NULL OR expires_at > ?)",
                r -> r.getInt(1), id, now) != null;
    }

    public void add(boolean fromMinecraft, String kind, String guildId, String discordId, UUID uuid, long mcCase, long now) {
        db.update("INSERT INTO dc_mod_mirrors(origin, kind, guild_id, discord_id, uuid, mc_case, created_at) VALUES (?, ?, ?, ?, ?, ?, ?)",
                fromMinecraft ? "MINECRAFT" : "DISCORD", kind, guildId, discordId, uuid.toString(), mcCase, now);
    }

    /** True when the Minecraft case was itself made by the sync. */
    public boolean cameFromDiscord(String kind, long mcCase) {
        return db.queryOne("SELECT 1 FROM dc_mod_mirrors WHERE origin = 'DISCORD' AND kind = ? AND mc_case = ? LIMIT 1", r -> r.getInt(1), kind, mcCase) != null;
    }

    /** Copies placed on Discord that are not lifted yet. */
    public List<Mirror> openOnDiscord() {
        return db.query("SELECT " + COLUMNS + " FROM dc_mod_mirrors WHERE origin = 'MINECRAFT' AND lifted_at IS NULL ORDER BY id", MirrorStore::map);
    }

    public List<Mirror> openFor(String kind, String guildId, String discordId) {
        return db.query("SELECT " + COLUMNS + " FROM dc_mod_mirrors WHERE kind = ? AND guild_id = ? AND discord_id = ? AND lifted_at IS NULL",
                MirrorStore::map, kind, guildId, discordId);
    }

    public void lifted(long id, long now) {
        db.update("UPDATE dc_mod_mirrors SET lifted_at = ? WHERE id = ? AND lifted_at IS NULL", now, id);
    }

    private static Mirror map(ResultSet r) throws SQLException {
        return new Mirror(r.getLong(1), r.getString(2).equals("MINECRAFT"), r.getString(3), r.getString(4), r.getString(5),
                UUID.fromString(r.getString(6)), r.getLong(7));
    }
}
