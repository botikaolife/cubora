package com.mcserver.discordbot.admin;

import com.mcserver.discordbot.db.Database;

import java.time.Instant;
import java.util.List;

/** Append-only log of tier 2/3 actions taken from Discord (table {@code admin_audit}, migration v4). */
public class AdminAuditStore {

    public record Entry(long id, String guildId, String actorDiscordId, String actorDiscordName,
                        String actorMinecraftName, String tier, String action, String detail, long createdAt) { }

    private final Database db;

    public AdminAuditStore(Database db) {
        this.db = db;
    }

    public void record(String guildId, String actorDiscordId, String actorDiscordName, String actorMinecraftName,
                       Tier tier, String action, String detail) {
        db.update("INSERT INTO admin_audit(guild_id, actor_discord_id, actor_discord_name, actor_minecraft_name,"
                        + " tier, action, detail, created_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                guildId, actorDiscordId, actorDiscordName, actorMinecraftName == null ? "" : actorMinecraftName,
                tier.name(), action, detail == null ? "" : detail, Instant.now().getEpochSecond());
    }

    public void recordAsync(String guildId, String actorDiscordId, String actorDiscordName, String actorMinecraftName,
                            Tier tier, String action, String detail) {
        db.async(() -> record(guildId, actorDiscordId, actorDiscordName, actorMinecraftName, tier, action, detail));
    }

    /** Newest first. */
    public List<Entry> recent(int limit) {
        return db.query("SELECT id, guild_id, actor_discord_id, actor_discord_name, actor_minecraft_name, tier, action,"
                        + " detail, created_at FROM admin_audit ORDER BY id DESC LIMIT ?",
                row -> new Entry(row.getLong(1), row.getString(2), row.getString(3), row.getString(4),
                        row.getString(5), row.getString(6), row.getString(7), row.getString(8), row.getLong(9)),
                limit);
    }
}
