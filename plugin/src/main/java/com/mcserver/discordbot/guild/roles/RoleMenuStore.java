package com.mcserver.discordbot.guild.roles;

import com.mcserver.discordbot.db.Database;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;

/** Role menus in {@code dc_role_menus}, always looked up together with the server id. */
public class RoleMenuStore {

    private final Database db;

    public RoleMenuStore(Database db) {
        this.db = db;
    }

    public long create(String guildId, String title, boolean exclusive) {
        long[] id = new long[1];
        db.transaction(() -> {
            db.update("INSERT INTO dc_role_menus(guild_id, title, exclusive) VALUES (?, ?, ?)", guildId, title, exclusive);
            id[0] = db.queryOne("SELECT last_insert_rowid()", r -> r.getLong(1));
        });
        return id[0];
    }

    public RoleMenu find(String guildId, long id) {
        return db.queryOne("SELECT id, guild_id, title, exclusive, roles, channel_id, message_id FROM dc_role_menus"
                + " WHERE guild_id = ? AND id = ?", RoleMenuStore::map, guildId, id);
    }

    public List<RoleMenu> list(String guildId) {
        return db.query("SELECT id, guild_id, title, exclusive, roles, channel_id, message_id FROM dc_role_menus"
                + " WHERE guild_id = ? ORDER BY id", RoleMenuStore::map, guildId);
    }

    public void setRoles(String guildId, long id, Map<String, String> roles) {
        db.update("UPDATE dc_role_menus SET roles = ? WHERE guild_id = ? AND id = ?", RoleMenu.formatRoles(roles), guildId, id);
    }

    public void setPosted(String guildId, long id, String channelId, String messageId) {
        db.update("UPDATE dc_role_menus SET channel_id = ?, message_id = ? WHERE guild_id = ? AND id = ?",
                channelId, messageId, guildId, id);
    }

    public boolean delete(String guildId, long id) {
        return db.update("DELETE FROM dc_role_menus WHERE guild_id = ? AND id = ?", guildId, id) > 0;
    }

    private static RoleMenu map(ResultSet r) throws SQLException {
        return new RoleMenu(r.getLong(1), r.getString(2), r.getString(3), r.getInt(4) == 1,
                RoleMenu.parseRoles(r.getString(5)), r.getString(6), r.getString(7));
    }
}
