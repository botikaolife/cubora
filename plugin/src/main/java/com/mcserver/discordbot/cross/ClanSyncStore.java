package com.mcserver.discordbot.cross;

import com.mcserver.discordbot.db.Database;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** The Discord role and channel the bot made for each clan, and who it gave the role to. Blocking. */
public final class ClanSyncStore {

    /** {@code channelId} is "" while the clan has no channel. */
    public record Link(String guildId, long clanId, String roleId, String channelId) { }

    private final Database db;

    public ClanSyncStore(Database db) {
        this.db = db;
    }

    public List<Link> links(String guildId) {
        return db.query("SELECT guild_id, clan_id, role_id, channel_id FROM dc_clan_links WHERE guild_id = ? ORDER BY clan_id",
                r -> new Link(r.getString(1), r.getLong(2), r.getString(3), r.getString(4)), guildId);
    }

    /** A new role starts with nobody in it, so who had the old one is forgotten. */
    public void role(String guildId, long clanId, String roleId, long now) {
        db.transaction(() -> {
            db.update("DELETE FROM dc_clan_roles WHERE guild_id = ? AND clan_id = ?", guildId, clanId);
            db.update("INSERT INTO dc_clan_links(guild_id, clan_id, role_id, created_at) VALUES (?,?,?,?)"
                    + " ON CONFLICT(guild_id, clan_id) DO UPDATE SET role_id = excluded.role_id", guildId, clanId, roleId, now);
        });
    }

    public void channel(String guildId, long clanId, String channelId) {
        db.update("UPDATE dc_clan_links SET channel_id = ? WHERE guild_id = ? AND clan_id = ?", channelId, guildId, clanId);
    }

    public void forget(String guildId, long clanId) {
        db.transaction(() -> {
            db.update("DELETE FROM dc_clan_roles WHERE guild_id = ? AND clan_id = ?", guildId, clanId);
            db.update("DELETE FROM dc_clan_links WHERE guild_id = ? AND clan_id = ?", guildId, clanId);
        });
    }

    public Set<String> holders(String guildId, long clanId) {
        return new HashSet<>(db.query("SELECT discord_id FROM dc_clan_roles WHERE guild_id = ? AND clan_id = ?", r -> r.getString(1), guildId, clanId));
    }

    public void gave(String guildId, long clanId, String discordId) {
        db.update("INSERT INTO dc_clan_roles(guild_id, clan_id, discord_id) VALUES (?,?,?) ON CONFLICT(guild_id, clan_id, discord_id) DO NOTHING",
                guildId, clanId, discordId);
    }

    public void took(String guildId, long clanId, String discordId) {
        db.update("DELETE FROM dc_clan_roles WHERE guild_id = ? AND clan_id = ? AND discord_id = ?", guildId, clanId, discordId);
    }
}
