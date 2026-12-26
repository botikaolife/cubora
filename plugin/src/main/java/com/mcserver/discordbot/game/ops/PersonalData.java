package com.mcserver.discordbot.game.ops;

import com.mcserver.discordbot.db.Database;
import net.dv8tion.jda.api.utils.data.DataArray;
import net.dv8tion.jda.api.utils.data.DataObject;

import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/**
 * Which table says what about a person, and what a copy or a deletion does with it. Every table of the database is
 * either here or in {@link #NOTHING}; a test checks that, so a new table can't be forgotten. Blocking.
 */
public final class PersonalData {

    /** @param uuid null for someone who is only on Discord @param discordId empty when no Discord account is known */
    public record Person(UUID uuid, String name, String discordId) {
        String id() {
            return uuid == null ? "" : uuid.toString();
        }
    }

    /** DELETE removes the rows. GHOST keeps them for others (the other side of a payment, say) without saying who it was. KEEP is for the safety of the server. */
    enum Rule { DELETE, GHOST, KEEP }

    /** A column with the person in it, and the column with their name beside it, if there is one. */
    private record Who(String column, boolean discord, String nameColumn) { }

    static final class Part {
        final String table;
        final String title;
        final Rule rule;
        private final List<Who> who = new ArrayList<>();
        private final Set<String> hidden = new TreeSet<>();
        private final List<String> cleared = new ArrayList<>();
        private String only = "";
        private boolean secret;

        private Part(String table, String title, Rule rule) {
            this.table = table;
            this.title = title;
            this.rule = rule;
        }

        private Part mc(String column) { return mc(column, null); }

        private Part mc(String column, String nameColumn) {
            who.add(new Who(column, false, nameColumn));
            return this;
        }

        private Part dc(String column) {
            who.add(new Who(column, true, null));
            return this;
        }

        /** Left out of copies: about others, or useless to read. */
        private Part hide(String... columns) {
            hidden.addAll(List.of(columns));
            return this;
        }

        /** Emptied when the person goes: free text that they wrote. */
        private Part clear(String... columns) {
            cleared.addAll(List.of(columns));
            return this;
        }

        /** Only these rows are deleted or changed. */
        private Part only(String condition) {
            only = " AND " + condition;
            return this;
        }

        /** Never in a copy; the person is told that it exists. */
        private Part secret() {
            secret = true;
            return this;
        }
    }

    static final String GHOST_NAME = "deleted player";

    private static Part delete(String table, String title) { return new Part(table, title, Rule.DELETE); }

    private static Part ghost(String table, String title) { return new Part(table, title, Rule.GHOST); }

    private static Part keep(String table, String title) { return new Part(table, title, Rule.KEEP); }

    static final List<Part> PARTS = List.of(
            // Accounts
            delete("players", "Name and last visit").mc("uuid"),
            delete("links", "Linked Discord account").mc("uuid").dc("discord_id"),
            delete("mc_link_history", "Earlier Discord links").mc("uuid").dc("discord_id").hide("actor"),
            delete("mc_account_prefs", "Player card choices").mc("uuid"),
            delete("link_prompt", "Link question").mc("uuid"),
            delete("mc_passwords", "Password for this server").mc("uuid").hide("hash"),
            delete("mc_whitelist_requests", "Whitelist requests").mc("uuid").hide("decided_by"),
            // Playing
            delete("pvp", "PvP switch").mc("uuid"),
            delete("homes", "Homes").mc("uuid"),
            delete("kit_claims", "Kits taken").mc("uuid"),
            delete("player_stats", "Statistics").mc("uuid"),
            delete("mc_activity", "Joins, deaths and commands").mc("player_uuid"),
            delete("mc_nicknames", "Nickname").mc("uuid"),
            ghost("mc_blocklog", "Blocks changed").mc("player_uuid", "player_name"),
            delete("mc_claims", "Claimed land").mc("owner_uuid"),
            delete("mc_claim_trust", "Trust on claims").mc("owner_uuid").mc("trusted_uuid"),
            delete("mc_counters", "Counters").mc("uuid"),
            delete("mc_achievements", "Achievements").mc("uuid"),
            delete("mc_season_xp", "Season progress").mc("uuid"),
            delete("mc_season_claims", "Season rewards").mc("uuid"),
            delete("mc_quest_progress", "Quests").mc("uuid"),
            delete("mc_jobs", "Jobs").mc("uuid"),
            delete("mc_crate_keys", "Crate keys").mc("uuid"),
            delete("mc_backpacks", "Backpack").mc("uuid").hide("items"),
            delete("mc_deliveries", "Items waiting in /collect").mc("uuid").hide("item"),
            delete("mc_daily_claims", "Daily rewards").mc("uuid"),
            delete("mc_play_rewards", "Rewards from matches, events and bundles").mc("uuid").hide("reward"),
            delete("mc_auto_players", "Automations that ran for you").mc("uuid"),
            // Money
            delete("balances", "Money").mc("uuid"),
            delete("mc_bank", "Bank").mc("uuid"),
            ghost("eco_log", "Payments").mc("from_uuid").mc("to_uuid").mc("actor"),
            ghost("trade_log", "Trades").mc("a_uuid").mc("b_uuid"),
            keep("trade_escrow", "Items in an unfinished trade").mc("uuid").hide("items"),
            ghost("mc_banknotes", "Banknotes").mc("issuer_uuid").mc("redeemed_by"),
            ghost("mc_bounties", "Bounties").mc("target_uuid", "target_name").mc("setter_uuid", "setter_name").mc("closed_by"),
            ghost("mc_auctions", "Auctions").mc("seller_uuid", "seller_name").mc("bidder_uuid", "bidder_name").mc("buyer_uuid").hide("item"),
            ghost("dc_payments", "Payments from Discord").mc("from_uuid").mc("to_uuid").dc("discord_id"),
            // Game modes
            // Someone who is out of a hardcore season stays out: deleting is no way back in.
            delete("mc_life_pools", "Lives and hearts").mc("uuid").only("out_at IS NULL"),
            ghost("mc_life_log", "Changes of lives and hearts").mc("actor").mc("target"),
            ghost("mc_heart_items", "Heart items").mc("made_by").mc("used_by"),
            delete("mc_kept_inventories", "Kept inventory").mc("uuid").hide("data"),
            delete("mc_world_items", "Items in other worlds").mc("uuid").hide("data", "ender"),
            delete("mc_plots", "Plots").mc("owner_uuid"),
            delete("mc_plot_trust", "Trust on plots").mc("uuid"),
            ghost("mc_islands", "Islands").mc("owner_uuid").only("deleted_at IS NOT NULL"),
            delete("mc_island_members", "Island membership").mc("uuid"),
            delete("mc_prison_ranks", "Mine rank").mc("uuid"),
            delete("mc_faction_members", "Faction membership").mc("uuid"),
            delete("mc_faction_power", "Faction power").mc("uuid"),
            delete("mc_characters", "Characters").mc("uuid"),
            // Other people
            delete("mc_friends", "Friends").mc("a_uuid").mc("b_uuid"),
            delete("mc_friend_requests", "Friend requests").mc("from_uuid").mc("to_uuid"),
            delete("mc_social_privacy", "Choices who may reach you").mc("uuid"),
            // Being ignored by someone is that person's business, so only the own list is in a copy.
            delete("mc_ignores", "Players you ignore").mc("owner_uuid"),
            delete("mc_clan_members", "Clan membership").mc("uuid"),
            delete("mc_group_members", "Permission groups").mc("uuid").hide("given_by"),
            ghost("mc_group_log", "Permission groups you had").mc("uuid", "name").hide("actor"),
            delete("mc_chest_shops", "Chest shops").mc("owner_uuid").hide("item"),
            ghost("mc_chest_sales", "Chest shop sales").mc("owner_uuid").mc("other_uuid", "other_name"),
            delete("mc_hub_places", "Where you were before the hub").mc("uuid"),
            delete("mc_hub_runs", "Endless parkour").mc("uuid"),
            delete("mc_shop_holds", "Items on their way from a chest shop").mc("uuid").hide("item"),
            // Arenas and events
            keep("mc_match_kept", "Things kept during a match").mc("uuid").hide("data"),
            ghost("mc_match_players", "Matches").mc("uuid", "name"),
            delete("mc_game_stats", "Match statistics").mc("uuid"),
            ghost("mc_game_event_entries", "Game events").mc("uuid", "name"),
            // Discord
            delete("levels", "Discord levels").dc("user_id"),
            delete("dc_profiles", "Discord profile").dc("user_id"),
            delete("dc_applications", "Applications").dc("user_id").hide("reviewer_id"),
            ghost("dc_tickets", "Tickets").dc("owner_id").clear("answers", "transcript", "topic").only("status <> 'OPEN'").hide("claimed_by", "assigned_to", "closed_by"),
            ghost("dc_suggestions", "Suggestions").dc("author_id").hide("decided_by"),
            ghost("dc_giveaways", "Giveaways you started").dc("host_id").hide("winner_ids"),
            delete("dc_setting_vote_answers", "Votes on server settings").dc("discord_id"),
            delete("dc_giveaway_entries", "Giveaway entries").dc("user_id"),
            ghost("dc_events", "Discord events you started").dc("host_id"),
            delete("dc_event_rsvps", "Answers to Discord events").dc("user_id"),
            delete("dc_rank_state", "Rank sync").mc("uuid"),
            delete("dc_notify_prefs", "Notification choices").dc("discord_id"),
            delete("dc_notify_settings", "Quiet hours").dc("discord_id"),
            delete("dc_notify_queue", "Notifications waiting").dc("discord_id"),
            keep("dc_temp_voice", "Voice rooms that are open").dc("owner_id"),
            keep("dc_clan_roles", "Clan roles on Discord").dc("discord_id"),
            // Safety of the server: kept after a deletion, or a ban would end with it.
            keep("mc_punishments", "Mutes, warnings and freezes").mc("target_uuid").hide("actor_uuid", "actor_name", "revoked_by"),
            keep("mc_sanctions", "Kicks and bans").mc("target_uuid").hide("actor_uuid", "actor_name", "revoked_by"),
            keep("mc_appeals", "Appeals").mc("player_uuid").hide("decided_by"),
            keep("mc_reports", "Reports you made").mc("reporter_uuid").hide("assignee"),
            keep("mod_actions", "Discord punishments").dc("user_id").hide("moderator"),
            keep("dc_mod_mirrors", "Punishments that count on both sides").mc("uuid").dc("discord_id"),
            keep("mc_address_marks", "Scrambled address").mc("uuid").hide("mark"),
            keep("mc_staff_access", "Staff access").mc("uuid").hide("reviewed_by"),
            keep("admin_audit", "Staff actions on Discord").dc("actor_discord_id"),
            keep("dc_audit", "Staff actions in the community").dc("actor_id").secret(),
            keep("dc_case_notes", "Notes that you wrote as staff").dc("author_id").secret(),
            keep("mc_data_requests", "Requests about your data").mc("uuid").hide("decided_by"));

    /** Mail has two sides: what was sent to the person goes, what they sent stays with who got it. */
    private static final Part MAIL_TO = delete("mc_mail", "Mail you got").mc("to_uuid").hide("to_uuid");
    private static final Part MAIL_FROM = ghost("mc_mail", "Mail you sent").mc("from_uuid", "from_name").hide("read_at");
    /** Handled by {@link #erase} by hand, because a name or id is inside a text. */
    static final Set<String> SPECIAL = Set.of("mc_mail", "mc_clans", "mc_matches", "mc_auto_values");

    /**
     * Tables without personal data, or with a name only where the server needs it: who did what as staff (audit trails,
     * setting changes, clan history) and the names in results.
     */
    static final Set<String> NOTHING = Set.of("settings", "warps", "server_locations", "module_settings", "setup_state", "mc_audit", "dc_starboard", "dc_role_menus", "dc_rank_links",
            "dc_role_permissions", "mc_cursors", "dc_feeds", "mc_profiles", "mc_profile_revisions", "mc_profile_applies", "mc_profile_changes", "mc_mode_worlds", "mc_worlds", "mc_world_options", "mc_island_challenges",
            "mc_mines", "mc_factions", "mc_faction_land", "mc_faction_relations", "mc_clan_homes", "mc_clan_log", "dc_clan_links", "mc_arenas", "mc_game_events", "dc_event_posts",
            "mc_auto_rules", "mc_auto_runs", "mc_groups", "mc_group_rules", "mc_hub", "mc_hub_npcs", "mc_hub_blocks", "mc_health", "mc_health_days", "dc_setting_votes", "mc_ops_values", "mc_signals", "mc_action_reviews");

    private PersonalData() { }

    private static List<Part> all() {
        List<Part> out = new ArrayList<>(PARTS);
        out.add(MAIL_TO);
        out.add(MAIL_FROM);
        return out;
    }

    // ---- looking

    /** How many entries there are about someone, by title. Empty ones are left out. */
    public static Map<String, Integer> count(Database db, Person p) {
        Map<String, Integer> out = new LinkedHashMap<>();
        for (Part part : all()) {
            List<Object> args = new ArrayList<>();
            String where = where(part, p, args);
            if (where == null) continue;
            Integer n = db.queryOne("SELECT COUNT(*) FROM " + part.table + " WHERE " + where, r -> r.getInt(1), args.toArray());
            if (n != null && n > 0) out.put(part.title, n);
        }
        return out;
    }

    /** Everything about someone that they may read, as JSON. */
    public static String export(Database db, Person p, long now) {
        DataObject data = DataObject.empty();
        DataArray untold = DataArray.empty();
        for (Part part : all()) {
            List<Object> args = new ArrayList<>();
            String where = where(part, p, args);
            if (where == null) continue;
            DataArray rows = DataArray.empty();
            db.query("SELECT * FROM " + part.table + " WHERE " + where, r -> rows.add(row(r, part)), args.toArray());
            if (rows.isEmpty()) continue;
            if (part.secret) untold.add(part.title);
            else data.put(part.title, rows);
        }
        return DataObject.empty()
                .put("about", DataObject.empty().put("player", p.name()).put("uuid", p.id()).put("discord", p.discordId()).put("made", Instant.ofEpochSecond(now).toString())
                        .put("note", "This is what Cubora stores about you. Items are left out, and so is who reported you or decided about you. What Minecraft itself stores"
                                + " (inventory, position, advancements) is in the server's world folder and not in here. Times are in seconds since 1970."))
                .put("data", data).put("stored too, but not shown", untold).toPrettyString();
    }

    private static DataObject row(ResultSet r, Part part) throws SQLException {
        DataObject out = DataObject.empty();
        ResultSetMetaData meta = r.getMetaData();
        for (int i = 1; i <= meta.getColumnCount(); i++) {
            String column = meta.getColumnName(i);
            Object v = r.getObject(i);
            if (v == null || part.hidden.contains(column)) continue;
            out.put(column, v instanceof Number ? v : v.toString());
        }
        return out;
    }

    /** The condition for the rows about someone, or null when they have no account of that side. */
    private static String where(Part part, Person p, List<Object> args) {
        List<String> or = new ArrayList<>();
        for (Who w : part.who) {
            String id = id(w, p);
            if (id.isEmpty()) continue;
            or.add(w.column() + " = ?");
            args.add(id);
        }
        return or.isEmpty() ? null : "(" + String.join(" OR ", or) + ")";
    }

    private static String id(Who w, Person p) {
        return w.discord() ? p.discordId() : p.id();
    }

    // ---- deleting

    /** What has to end first, because it also belongs to others or money and items would be lost. */
    public static List<String> blockers(Database db, Person p) {
        String id = p.id();
        List<String> out = new ArrayList<>();
        check(db, out, "leads a clan (/clan leader or /clan disband)", "SELECT 1 FROM mc_clan_members WHERE uuid = ? AND role = 'LEADER'", id);
        check(db, out, "leads a faction (/faction leader or /faction disband)", "SELECT 1 FROM mc_faction_members WHERE uuid = ? AND role = 'LEADER'", id);
        check(db, out, "owns an island (/island delete)", "SELECT 1 FROM mc_islands WHERE owner_uuid = ? AND deleted_at IS NULL", id);
        check(db, out, "has a running auction or bid", "SELECT 1 FROM mc_auctions WHERE status = 'ACTIVE' AND (seller_uuid = ? OR bidder_uuid = ?)", id, id);
        check(db, out, "has an open bounty, set by them or on them", "SELECT 1 FROM mc_bounties WHERE status = 'OPEN' AND (setter_uuid = ? OR target_uuid = ?)", id, id);
        check(db, out, "has items from an unfinished trade (they get them back when they join)", "SELECT 1 FROM trade_escrow WHERE uuid = ?", id);
        check(db, out, "has things kept from a match (they get them back when they join)", "SELECT 1 FROM mc_match_kept WHERE uuid = ?", id);
        if (!p.discordId().isEmpty()) check(db, out, "has an open ticket", "SELECT 1 FROM dc_tickets WHERE status = 'OPEN' AND owner_id = ?", p.discordId());
        return out;
    }

    private static void check(Database db, List<String> out, String text, String sql, Object... args) {
        if (!db.query(sql, r -> 1, args).isEmpty()) out.add(text);
    }

    /**
     * Deletes what can go and takes the name off the rest, all or nothing. Only while no module has the player in memory:
     * at the start of the server.
     *
     * @return how many rows were deleted or changed
     */
    static int erase(Database db, Person p) {
        int[] rows = new int[1];
        UUID ghost = UUID.randomUUID();
        String id = p.id();
        db.transaction(() -> {
            // First what is found through rows that go or change below.
            if (!id.isEmpty()) rows[0] += insideTexts(db, id);
            for (Part part : all()) if (part.rule != Rule.KEEP) rows[0] += apply(db, part, p, ghost);
        });
        return rows[0];
    }

    private static int insideTexts(Database db, String id) {
        int rows = 0;
        for (Map.Entry<Long, String> m : texts(db, "SELECT id, winners FROM mc_matches WHERE id IN (SELECT match_id FROM mc_match_players WHERE uuid = ? AND place = 1)", id).entrySet()) {
            List<String> names = new ArrayList<>(Arrays.asList(m.getValue().split(", ")));
            for (String name : names(db, "SELECT name FROM mc_match_players WHERE match_id = ? AND uuid = ?", m.getKey(), id)) Collections.replaceAll(names, name, GHOST_NAME);
            rows += db.update("UPDATE mc_matches SET winners = ? WHERE id = ?", String.join(", ", names), m.getKey());
        }
        for (Map.Entry<Long, String> c : texts(db, "SELECT id, roster FROM mc_clans WHERE roster LIKE ?", "%" + id + "%").entrySet()) {
            List<String> left = Arrays.stream(c.getValue().split(",")).filter(m -> !m.startsWith(id)).toList();
            rows += db.update("UPDATE mc_clans SET roster = ? WHERE id = ?", String.join(",", left), c.getKey());
        }
        rows += db.update("DELETE FROM mc_plot_trust WHERE EXISTS (SELECT 1 FROM mc_plots p WHERE p.px = mc_plot_trust.px AND p.pz = mc_plot_trust.pz AND p.owner_uuid = ?)", id);
        rows += db.update("DELETE FROM mc_ignores WHERE ignored_uuid = ?", id);
        rows += db.update("DELETE FROM mc_auto_values WHERE key = ?", "rank:" + id);
        return rows;
    }

    private static int apply(Database db, Part part, Person p, UUID ghost) {
        if (part.rule == Rule.DELETE) {
            List<Object> args = new ArrayList<>();
            String where = where(part, p, args);
            return where == null ? 0 : db.update("DELETE FROM " + part.table + " WHERE " + where + part.only, args.toArray());
        }
        int rows = 0;
        for (Who w : part.who) {
            String id = id(w, p);
            if (id.isEmpty()) continue;
            StringBuilder set = new StringBuilder(w.column() + " = ?");
            List<Object> args = new ArrayList<>();
            args.add(w.discord() ? "0" : ghost.toString());
            if (w.nameColumn() != null) {
                set.append(", ").append(w.nameColumn()).append(" = ?");
                args.add(GHOST_NAME);
            }
            for (String c : part.cleared) set.append(", ").append(c).append(" = ''");
            args.add(id);
            rows += db.update("UPDATE " + part.table + " SET " + set + " WHERE " + w.column() + " = ?" + part.only, args.toArray());
        }
        return rows;
    }

    private static Map<Long, String> texts(Database db, String sql, Object... args) {
        Map<Long, String> out = new LinkedHashMap<>();
        db.query(sql, r -> out.put(r.getLong(1), r.getString(2)), args);
        return out;
    }

    private static List<String> names(Database db, String sql, Object... args) {
        return db.query(sql, r -> r.getString(1), args);
    }
}
