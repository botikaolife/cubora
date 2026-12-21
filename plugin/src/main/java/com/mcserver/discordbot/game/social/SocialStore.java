package com.mcserver.discordbot.game.social;

import com.mcserver.discordbot.db.Database;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** Ignore lists and nicknames in SQLite. Every method blocks: call it on the database thread. */
public class SocialStore {

    private final Database db;

    public SocialStore(Database db) {
        this.db = db;
    }

    /** Ignored player UUID to last known name. */
    public Map<UUID, String> ignores(UUID owner) {
        Map<UUID, String> out = new LinkedHashMap<>();
        db.query("SELECT ignored_uuid, ignored_name FROM mc_ignores WHERE owner_uuid = ? ORDER BY created_at",
                r -> out.put(UUID.fromString(r.getString(1)), r.getString(2)), owner.toString());
        return out;
    }

    public void addIgnore(UUID owner, UUID ignored, String name, long now) {
        db.update("INSERT INTO mc_ignores(owner_uuid, ignored_uuid, ignored_name, created_at) VALUES (?,?,?,?)"
                + " ON CONFLICT(owner_uuid, ignored_uuid) DO UPDATE SET ignored_name = excluded.ignored_name",
                owner.toString(), ignored.toString(), name, now);
    }

    public void removeIgnore(UUID owner, UUID ignored) {
        db.update("DELETE FROM mc_ignores WHERE owner_uuid = ? AND ignored_uuid = ?", owner.toString(), ignored.toString());
    }

    public String nickname(UUID player) {
        return db.queryOne("SELECT nickname FROM mc_nicknames WHERE uuid = ?", r -> r.getString(1), player.toString());
    }

    public void setNickname(UUID player, String nick, long now) {
        if (nick == null) {
            db.update("DELETE FROM mc_nicknames WHERE uuid = ?", player.toString());
            return;
        }
        db.update("INSERT INTO mc_nicknames(uuid, nickname, updated_at) VALUES (?,?,?)"
                + " ON CONFLICT(uuid) DO UPDATE SET nickname = excluded.nickname, updated_at = excluded.updated_at",
                player.toString(), nick, now);
    }
}
