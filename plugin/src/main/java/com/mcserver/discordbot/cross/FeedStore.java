package com.mcserver.discordbot.cross;

import com.mcserver.discordbot.bridge.BridgeFormat;
import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.arena.GameKind;
import com.mcserver.discordbot.game.progress.Achievements;
import com.mcserver.discordbot.game.util.Money;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;

/** Where feeds go ({@code dc_feeds}) and the new rows of each kind as ready text. Blocking. */
public final class FeedStore {

    public record Route(String guildId, FeedKind kind, String channelId) { }

    public record Item(long cursor, long at, String text) { }

    private record Source(String name, String table, String key, String sql) { }

    private final Database db;

    public FeedStore(Database db) {
        this.db = db;
    }

    public List<Route> routes() {
        return db.query("SELECT guild_id, kind, channel_id FROM dc_feeds ORDER BY guild_id, kind",
                r -> new Route(r.getString(1), FeedKind.valueOf(r.getString(2)), r.getString(3)));
    }

    public void set(String guildId, FeedKind kind, String channelId) {
        if (channelId == null) db.update("DELETE FROM dc_feeds WHERE guild_id = ? AND kind = ?", guildId, kind.name());
        else db.update("INSERT INTO dc_feeds(guild_id, kind, channel_id) VALUES (?, ?, ?)"
                + " ON CONFLICT(guild_id, kind) DO UPDATE SET channel_id = excluded.channel_id", guildId, kind.name(), channelId);
    }

    /** One kind can read several tables; each has its own position. */
    static List<String> sources(FeedKind kind) {
        return kind == FeedKind.PUNISHMENTS ? List.of("sanctions", "punishments") : List.of(kind.name().toLowerCase(java.util.Locale.ROOT));
    }

    private static Source source(String name) {
        return switch (name) {
            case "sanctions" -> new Source(name, "mc_sanctions", "id",
                    "SELECT id, created_at, target_name, actor_name, kind, reason, expires_at FROM mc_sanctions WHERE id > ? ORDER BY id LIMIT 20");
            case "punishments" -> new Source(name, "mc_punishments", "id",
                    "SELECT id, created_at, target_name, actor_name, kind, reason, expires_at FROM mc_punishments WHERE id > ? ORDER BY id LIMIT 20");
            case "reports" -> new Source(name, "mc_reports", "id",
                    "SELECT id, created_at, reporter_name, target_name, reason FROM mc_reports WHERE id > ? ORDER BY id LIMIT 20");
            case "appeals" -> new Source(name, "mc_appeals", "id",
                    "SELECT id, created_at, player_name, case_ref, body FROM mc_appeals WHERE id > ? ORDER BY id LIMIT 20");
            case "staff_actions" -> new Source(name, "mc_audit", "id",
                    "SELECT id, created_at, actor, action, target, detail FROM mc_audit WHERE id > ? ORDER BY id LIMIT 20");
            case "whitelist" -> new Source(name, "mc_whitelist_requests", "rowid",
                    "SELECT rowid, requested_at, name FROM mc_whitelist_requests WHERE rowid > ? AND status = 'PENDING' ORDER BY rowid LIMIT 20");
            case "achievements" -> new Source(name, "mc_achievements", "rowid",
                    "SELECT a.rowid, a.unlocked_at, COALESCE(p.name, 'A player'), a.id FROM mc_achievements a LEFT JOIN players p ON p.uuid = a.uuid"
                            + " WHERE a.rowid > ? ORDER BY a.rowid LIMIT 20");
            case "auctions" -> new Source(name, "mc_auctions", "id",
                    "SELECT id, created_at, seller_name, summary, kind, price FROM mc_auctions WHERE id > ? ORDER BY id LIMIT 20");
            case "bounties" -> new Source(name, "mc_bounties", "id",
                    "SELECT id, created_at, setter_name, target_name, amount FROM mc_bounties WHERE id > ? ORDER BY id LIMIT 20");
            // Tournament rounds are left out: the event itself is announced with its result.
            case "matches" -> new Source(name, "mc_matches", "id",
                    "SELECT id, created_at, game, arena, winners FROM mc_matches WHERE id > ? AND event_id IS NULL AND winners <> '' ORDER BY id LIMIT 20");
            default -> throw new IllegalArgumentException(name);
        };
    }

    static String endSql(String source) {
        Source s = source(source);
        return "SELECT MAX(" + s.key() + ") FROM " + s.table();
    }

    List<Item> after(String source, long cursor, String currency) {
        Source s = source(source);
        return db.query(s.sql(), r -> new Item(r.getLong(1), r.getLong(2), text(source, r, currency)), cursor);
    }

    private static String b(String raw) {
        return "**" + e(raw) + "**";
    }

    private static String e(String raw) {
        return raw == null ? "" : BridgeFormat.escapeMarkdown(BridgeFormat.stripLegacyCodes(raw));
    }

    private static String text(String source, ResultSet r, String currency) throws SQLException {
        return switch (source) {
            case "sanctions", "punishments" -> {
                long end = r.getLong(7);
                boolean permanent = r.wasNull();
                String verb = switch (r.getString(5)) {
                    case "BAN" -> "banned";
                    case "KICK" -> "kicked";
                    case "MUTE" -> "muted";
                    default -> "warned";
                };
                yield "🔨 " + b(r.getString(4)) + " " + verb + " " + b(r.getString(3)) + (permanent ? "" : " until <t:" + end + ":f>")
                        + " (case " + (source.equals("sanctions") ? "B" : "P") + r.getLong(1) + "): " + e(r.getString(6));
            }
            case "reports" -> "🚩 " + b(r.getString(3)) + " reported " + b(r.getString(4)) + " (#" + r.getLong(1) + "): " + e(r.getString(5));
            case "appeals" -> "📨 " + b(r.getString(3)) + " appealed case " + r.getString(4) + " (#" + r.getLong(1) + "): " + e(r.getString(5));
            case "staff_actions" -> "🛡️ " + b(r.getString(3)) + " `" + r.getString(4).replace('`', '\'') + "` " + e(r.getString(5))
                    + (r.getString(6).isEmpty() ? "" : ": " + e(r.getString(6)));
            case "whitelist" -> "🚪 " + b(r.getString(3)) + " asked to join (not whitelisted). Decide with `/remote whitelist`.";
            case "achievements" -> {
                Achievements.Achievement a = Achievements.find(r.getString(4));
                yield "🏆 " + b(r.getString(3)) + " unlocked **" + (a == null ? e(r.getString(4)) : a.name()) + "**" + (a == null ? "" : ": " + a.description());
            }
            case "auctions" -> "🏷️ " + b(r.getString(3)) + " put " + b(r.getString(4)) + (r.getString(5).equals("BID") ? " up for bids from " : " on sale for ")
                    + Money.format(r.getLong(6), currency) + " (`/ah` in Minecraft)";
            case "matches" -> "⚔️ " + b(r.getString(5)) + " won " + GameKind.valueOf(r.getString(3)).label + " in " + e(r.getString(4));
            default -> "🎯 " + b(r.getString(3)) + " put a bounty of " + Money.format(r.getLong(5), currency) + " on " + b(r.getString(4));
        };
    }
}
