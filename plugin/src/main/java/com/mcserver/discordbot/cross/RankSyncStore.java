package com.mcserver.discordbot.cross;

import com.mcserver.discordbot.db.Database;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;

/** Rank, team and permission mappings and what the sync last saw. Blocking. */
public final class RankSyncStore {

    public enum Kind { RANK, TEAM }

    public record Mapping(long id, String guildId, Kind kind, String key, String roleId, SyncRule.Direction direction) { }

    public record RolePermission(String guildId, String roleId, String permission) { }

    /** A remembered state whose player is no longer linked to that Discord account. */
    public record Orphan(Mapping mapping, UUID uuid, String discordId, boolean member, boolean gaveRole) { }

    private static final String COLUMNS = "l.id, l.guild_id, l.kind, l.mc_key, l.role_id, l.direction";

    private final Database db;

    public RankSyncStore(Database db) {
        this.db = db;
    }

    public List<Mapping> mappings() {
        return db.query("SELECT " + COLUMNS + " FROM dc_rank_links l ORDER BY l.id", RankSyncStore::mapping);
    }

    public List<Mapping> mappings(String guildId) {
        return db.query("SELECT " + COLUMNS + " FROM dc_rank_links l WHERE l.guild_id = ? ORDER BY l.id", RankSyncStore::mapping, guildId);
    }

    /** False when that rank, team or role is already mapped in the server. */
    public boolean add(String guildId, Kind kind, String key, String roleId, SyncRule.Direction direction) {
        return db.update("INSERT OR IGNORE INTO dc_rank_links(guild_id, kind, mc_key, role_id, direction) VALUES (?, ?, ?, ?, ?)",
                guildId, kind.name(), key, roleId, direction.name()) > 0;
    }

    public boolean remove(String guildId, long id) {
        boolean[] gone = new boolean[1];
        db.transaction(() -> {
            gone[0] = db.update("DELETE FROM dc_rank_links WHERE guild_id = ? AND id = ?", guildId, id) > 0;
            if (gone[0]) db.update("DELETE FROM dc_rank_state WHERE link_id = ?", id);
        });
        return gone[0];
    }

    public SyncRule.State state(long mappingId, UUID uuid) {
        return db.queryOne("SELECT mc, dc, member FROM dc_rank_state WHERE link_id = ? AND uuid = ?",
                r -> new SyncRule.State(r.getInt(1) == 1, r.getInt(2) == 1, r.getInt(3) == 1), mappingId, uuid.toString());
    }

    public void saveState(long mappingId, UUID uuid, String discordId, SyncRule.State s) {
        db.update("INSERT INTO dc_rank_state(link_id, uuid, discord_id, mc, dc, member) VALUES (?, ?, ?, ?, ?, ?)"
                        + " ON CONFLICT(link_id, uuid) DO UPDATE SET discord_id = excluded.discord_id, mc = excluded.mc, dc = excluded.dc,"
                        + " member = excluded.member, gave_role = CASE WHEN excluded.dc = 0 THEN 0 ELSE gave_role END",
                mappingId, uuid.toString(), discordId, s.mc(), s.dc(), s.member());
    }

    /** Remembers that the sync gave the role, so unlinking takes back exactly that. */
    public void gaveRole(long mappingId, UUID uuid) {
        db.update("UPDATE dc_rank_state SET gave_role = 1 WHERE link_id = ? AND uuid = ?", mappingId, uuid.toString());
    }

    public void forget(long mappingId, UUID uuid) {
        db.update("DELETE FROM dc_rank_state WHERE link_id = ? AND uuid = ?", mappingId, uuid.toString());
    }

    public List<Orphan> orphans() {
        return db.query("SELECT " + COLUMNS + ", s.uuid, s.discord_id, s.member, s.gave_role FROM dc_rank_state s"
                        + " JOIN dc_rank_links l ON l.id = s.link_id"
                        + " LEFT JOIN links k ON k.uuid = s.uuid AND k.discord_id = s.discord_id WHERE k.uuid IS NULL LIMIT 100",
                r -> new Orphan(mapping(r), UUID.fromString(r.getString(7)), r.getString(8), r.getInt(9) == 1, r.getInt(10) == 1));
    }

    public List<RolePermission> permissions() {
        return db.query("SELECT guild_id, role_id, permission FROM dc_role_permissions ORDER BY role_id, permission",
                r -> new RolePermission(r.getString(1), r.getString(2), r.getString(3)));
    }

    public void addPermission(String guildId, String roleId, String permission) {
        db.update("INSERT OR IGNORE INTO dc_role_permissions(guild_id, role_id, permission) VALUES (?, ?, ?)", guildId, roleId, permission);
    }

    public boolean removePermission(String guildId, String roleId, String permission) {
        return db.update("DELETE FROM dc_role_permissions WHERE guild_id = ? AND role_id = ? AND permission = ?", guildId, roleId, permission) > 0;
    }

    private static Mapping mapping(ResultSet r) throws SQLException {
        return new Mapping(r.getLong(1), r.getString(2), Kind.valueOf(r.getString(3)), r.getString(4), r.getString(5),
                SyncRule.Direction.valueOf(r.getString(6)));
    }
}
