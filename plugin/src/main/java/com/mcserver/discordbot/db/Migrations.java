package com.mcserver.discordbot.db;

import java.util.List;

/**
 * Forward-only schema migrations, tracked with SQLite's {@code PRAGMA user_version}.
 *
 * Rules: never edit a step that has shipped - append a new one. Each step is a
 * list of statements run in a single transaction together with the version bump.
 */
final class Migrations {

    private Migrations() { }

    static final List<List<String>> STEPS = List.of(
            // v1: players, links, levels, moderation history, per-guild settings
            List.of(
                    "CREATE TABLE players ("
                            + " uuid TEXT PRIMARY KEY,"
                            + " name TEXT NOT NULL,"
                            + " updated_at INTEGER NOT NULL)",
                    "CREATE INDEX idx_players_name ON players(name COLLATE NOCASE)",

                    "CREATE TABLE links ("
                            + " uuid TEXT PRIMARY KEY,"
                            + " discord_id TEXT NOT NULL UNIQUE,"
                            + " linked_at INTEGER NOT NULL)",

                    "CREATE TABLE levels ("
                            + " guild_id TEXT NOT NULL,"
                            + " user_id TEXT NOT NULL,"
                            + " xp INTEGER NOT NULL DEFAULT 0,"
                            + " PRIMARY KEY (guild_id, user_id))",
                    "CREATE INDEX idx_levels_rank ON levels(guild_id, xp DESC)",

                    "CREATE TABLE mod_actions ("
                            + " id INTEGER PRIMARY KEY AUTOINCREMENT,"
                            + " guild_id TEXT NOT NULL,"
                            + " user_id TEXT NOT NULL,"
                            + " type TEXT NOT NULL,"
                            + " reason TEXT NOT NULL,"
                            + " moderator TEXT NOT NULL,"
                            + " created_at TEXT NOT NULL,"
                            + " revoked INTEGER NOT NULL DEFAULT 0)",
                    "CREATE INDEX idx_mod_actions_user ON mod_actions(guild_id, user_id)",

                    "CREATE TABLE settings ("
                            + " guild_id TEXT NOT NULL,"
                            + " key TEXT NOT NULL,"
                            + " value TEXT NOT NULL,"
                            + " PRIMARY KEY (guild_id, key))"
            ),
            // v2: per-player PvP toggle (no row = enabled)
            List.of(
                    "CREATE TABLE pvp ("
                            + " uuid TEXT PRIMARY KEY,"
                            + " enabled INTEGER NOT NULL DEFAULT 1)"
            ),
            // v3: players who chose "Skip" on the join link prompt (never asked again)
            List.of(
                    "CREATE TABLE link_prompt ("
                            + " uuid TEXT PRIMARY KEY,"
                            + " skipped_at INTEGER NOT NULL)"
            ),
            // v4: audit trail for tier 2/3 server actions taken from Discord (append only)
            List.of(
                    "CREATE TABLE admin_audit ("
                            + " id INTEGER PRIMARY KEY AUTOINCREMENT,"
                            + " guild_id TEXT NOT NULL,"
                            + " actor_discord_id TEXT NOT NULL,"
                            + " actor_discord_name TEXT NOT NULL,"
                            + " actor_minecraft_name TEXT NOT NULL DEFAULT '',"
                            + " tier TEXT NOT NULL,"
                            + " action TEXT NOT NULL,"
                            + " detail TEXT NOT NULL DEFAULT '',"
                            + " created_at INTEGER NOT NULL)",
                    "CREATE INDEX idx_admin_audit_time ON admin_audit(created_at)"
            ),
            // v5: gameplay - homes, warps, spawn, economy (+ ledger), trade log + escrow, kit claims, player statistics
            List.of(
                    "CREATE TABLE homes ("
                            + " uuid TEXT NOT NULL,"
                            + " name TEXT NOT NULL COLLATE NOCASE,"
                            + " world TEXT NOT NULL,"
                            + " x REAL NOT NULL, y REAL NOT NULL, z REAL NOT NULL,"
                            + " yaw REAL NOT NULL DEFAULT 0, pitch REAL NOT NULL DEFAULT 0,"
                            + " created_at INTEGER NOT NULL,"
                            + " PRIMARY KEY (uuid, name))",

                    "CREATE TABLE warps ("
                            + " name TEXT PRIMARY KEY COLLATE NOCASE,"
                            + " world TEXT NOT NULL,"
                            + " x REAL NOT NULL, y REAL NOT NULL, z REAL NOT NULL,"
                            + " yaw REAL NOT NULL DEFAULT 0, pitch REAL NOT NULL DEFAULT 0,"
                            + " icon TEXT NOT NULL DEFAULT '',"
                            + " created_by TEXT NOT NULL DEFAULT '',"
                            + " created_at INTEGER NOT NULL)",

                    "CREATE TABLE server_locations ("
                            + " key TEXT PRIMARY KEY,"
                            + " world TEXT NOT NULL,"
                            + " x REAL NOT NULL, y REAL NOT NULL, z REAL NOT NULL,"
                            + " yaw REAL NOT NULL DEFAULT 0, pitch REAL NOT NULL DEFAULT 0)",

                    // Balances are whole minor units (cents): no floating point anywhere near money.
                    "CREATE TABLE balances ("
                            + " uuid TEXT PRIMARY KEY,"
                            + " balance INTEGER NOT NULL CHECK (balance >= 0),"
                            + " updated_at INTEGER NOT NULL)",
                    "CREATE INDEX idx_balances_top ON balances(balance DESC)",

                    "CREATE TABLE eco_log ("
                            + " id INTEGER PRIMARY KEY AUTOINCREMENT,"
                            + " created_at INTEGER NOT NULL,"
                            + " type TEXT NOT NULL,"
                            + " from_uuid TEXT NOT NULL DEFAULT '',"
                            + " to_uuid TEXT NOT NULL DEFAULT '',"
                            + " amount INTEGER NOT NULL,"
                            + " from_after INTEGER,"
                            + " to_after INTEGER,"
                            + " actor TEXT NOT NULL DEFAULT '',"
                            + " note TEXT NOT NULL DEFAULT '')",
                    "CREATE INDEX idx_eco_log_from ON eco_log(from_uuid, id DESC)",
                    "CREATE INDEX idx_eco_log_to ON eco_log(to_uuid, id DESC)",

                    "CREATE TABLE trade_log ("
                            + " id INTEGER PRIMARY KEY AUTOINCREMENT,"
                            + " created_at INTEGER NOT NULL,"
                            + " a_uuid TEXT NOT NULL, b_uuid TEXT NOT NULL,"
                            + " a_items TEXT NOT NULL, b_items TEXT NOT NULL,"
                            + " a_money INTEGER NOT NULL DEFAULT 0, b_money INTEGER NOT NULL DEFAULT 0)",

                    // Items a player has put into an open trade window. Rows only survive a crash; they are handed back on next join.
                    "CREATE TABLE trade_escrow ("
                            + " uuid TEXT PRIMARY KEY,"
                            + " items TEXT NOT NULL,"
                            + " created_at INTEGER NOT NULL)",

                    "CREATE TABLE kit_claims ("
                            + " uuid TEXT NOT NULL,"
                            + " kit TEXT NOT NULL COLLATE NOCASE,"
                            + " claimed_at INTEGER NOT NULL,"
                            + " PRIMARY KEY (uuid, kit))",

                    "CREATE TABLE player_stats ("
                            + " uuid TEXT PRIMARY KEY,"
                            + " first_join INTEGER NOT NULL,"
                            + " last_seen INTEGER NOT NULL,"
                            + " joins INTEGER NOT NULL DEFAULT 0,"
                            + " playtime_seconds INTEGER NOT NULL DEFAULT 0,"
                            + " deaths INTEGER NOT NULL DEFAULT 0,"
                            + " kills INTEGER NOT NULL DEFAULT 0,"
                            + " mob_kills INTEGER NOT NULL DEFAULT 0,"
                            + " blocks_broken INTEGER NOT NULL DEFAULT 0,"
                            + " blocks_placed INTEGER NOT NULL DEFAULT 0)",
                    "CREATE INDEX idx_stats_playtime ON player_stats(playtime_seconds DESC)"
            ),
            // v6: shared module/settings model. Only explicit overrides are stored; config.yml and defaults fill the rest.
            List.of(
                    "CREATE TABLE module_settings ("
                            + " key TEXT PRIMARY KEY,"
                            + " value TEXT NOT NULL,"
                            + " updated_at INTEGER NOT NULL,"
                            + " updated_by TEXT NOT NULL DEFAULT '')"
            ),
            // v7: progress of the Minecraft /setup wizard (completed marker, chosen preset). Never read by gameplay code.
            List.of(
                    "CREATE TABLE setup_state ("
                            + " key TEXT PRIMARY KEY,"
                            + " value TEXT NOT NULL,"
                            + " updated_at INTEGER NOT NULL,"
                            + " updated_by TEXT NOT NULL DEFAULT '')"
            ),
            // v8: staff punishments (mutes and warnings). Never deleted, only revoked. The CHECKs repeat the rules of
            // game/mod/Punishment so a row that the model would refuse to read cannot be stored.
            List.of(
                    "CREATE TABLE mc_punishments ("
                            + " id INTEGER PRIMARY KEY AUTOINCREMENT,"
                            + " target_uuid TEXT NOT NULL,"
                            + " target_name TEXT NOT NULL CHECK (length(target_name) > 0),"
                            + " actor_uuid TEXT,"
                            + " actor_name TEXT NOT NULL CHECK (length(actor_name) > 0),"
                            + " kind TEXT NOT NULL CHECK (kind IN ('MUTE','WARN')),"
                            + " reason TEXT NOT NULL CHECK (length(reason) > 0),"
                            + " created_at INTEGER NOT NULL,"
                            + " expires_at INTEGER,"
                            + " revoked_at INTEGER,"
                            + " revoked_by TEXT,"
                            + " CHECK (kind = 'MUTE' OR expires_at IS NULL),"
                            + " CHECK (expires_at IS NULL OR expires_at > created_at),"
                            + " CHECK ((revoked_at IS NULL) = (revoked_by IS NULL)))",
                    "CREATE INDEX idx_punish_target ON mc_punishments(target_uuid, id)"
            ),
            // v9: Minecraft activity log (join, quit, death, optional commands). Rows are only removed by age. The CHECKs
            // repeat game/log/LogEntry and LogRules.MAX_DETAIL. A row with no place has no world and no coordinates.
            List.of(
                    "CREATE TABLE mc_activity ("
                            + " id INTEGER PRIMARY KEY AUTOINCREMENT,"
                            + " player_uuid TEXT NOT NULL,"
                            + " player_name TEXT NOT NULL CHECK (length(player_name) > 0),"
                            + " kind TEXT NOT NULL CHECK (kind IN ('JOIN','QUIT','DEATH','COMMAND')),"
                            + " detail TEXT NOT NULL CHECK (length(detail) <= 200),"
                            + " world TEXT CHECK (world IS NULL OR length(trim(world)) > 0),"
                            + " x INTEGER, y INTEGER, z INTEGER,"
                            + " created_at INTEGER NOT NULL CHECK (created_at >= 0),"
                            + " CHECK ((world IS NULL) = (x IS NULL)),"
                            + " CHECK ((world IS NULL) = (y IS NULL)),"
                            + " CHECK ((world IS NULL) = (z IS NULL)))",
                    "CREATE INDEX idx_activity_player ON mc_activity(player_uuid, created_at, id)",
                    "CREATE INDEX idx_activity_created ON mc_activity(created_at)"
            ),
            // v10: BETA-02/03 - social (ignores, nicknames), mail, bans and kicks, appeals, reports, whitelist requests,
            // land claims and trust, block history and the staff audit trail. Rows are never deleted by a module being
            // switched off; only mail and block history are pruned by age (their own retention settings).
            List.of(
                    "CREATE TABLE mc_ignores ("
                            + " owner_uuid TEXT NOT NULL,"
                            + " ignored_uuid TEXT NOT NULL,"
                            + " ignored_name TEXT NOT NULL,"
                            + " created_at INTEGER NOT NULL,"
                            + " PRIMARY KEY (owner_uuid, ignored_uuid))",
                    "CREATE TABLE mc_nicknames ("
                            + " uuid TEXT PRIMARY KEY,"
                            + " nickname TEXT NOT NULL CHECK (length(nickname) BETWEEN 1 AND 64),"
                            + " updated_at INTEGER NOT NULL)",
                    "CREATE TABLE mc_mail ("
                            + " id INTEGER PRIMARY KEY AUTOINCREMENT,"
                            + " to_uuid TEXT NOT NULL,"
                            + " from_uuid TEXT,"
                            + " from_name TEXT NOT NULL CHECK (length(from_name) > 0),"
                            + " body TEXT NOT NULL CHECK (length(body) BETWEEN 1 AND 256),"
                            + " created_at INTEGER NOT NULL,"
                            + " read_at INTEGER)",
                    "CREATE INDEX idx_mail_to ON mc_mail(to_uuid, id)",
                    "CREATE TABLE mc_sanctions ("
                            + " id INTEGER PRIMARY KEY AUTOINCREMENT,"
                            + " target_uuid TEXT NOT NULL,"
                            + " target_name TEXT NOT NULL CHECK (length(target_name) > 0),"
                            + " actor_uuid TEXT,"
                            + " actor_name TEXT NOT NULL CHECK (length(actor_name) > 0),"
                            + " kind TEXT NOT NULL CHECK (kind IN ('BAN','KICK')),"
                            + " reason TEXT NOT NULL CHECK (length(reason) > 0),"
                            + " created_at INTEGER NOT NULL,"
                            + " expires_at INTEGER,"
                            + " revoked_at INTEGER,"
                            + " revoked_by TEXT,"
                            + " CHECK (kind = 'BAN' OR expires_at IS NULL),"
                            + " CHECK ((revoked_at IS NULL) = (revoked_by IS NULL)))",
                    "CREATE INDEX idx_sanctions_target ON mc_sanctions(target_uuid, id)",
                    "CREATE TABLE mc_appeals ("
                            + " id INTEGER PRIMARY KEY AUTOINCREMENT,"
                            + " player_uuid TEXT NOT NULL,"
                            + " player_name TEXT NOT NULL,"
                            + " case_ref TEXT NOT NULL,"
                            + " body TEXT NOT NULL CHECK (length(body) BETWEEN 1 AND 256),"
                            + " status TEXT NOT NULL CHECK (status IN ('OPEN','ACCEPTED','DENIED')),"
                            + " created_at INTEGER NOT NULL,"
                            + " decided_by TEXT,"
                            + " decided_at INTEGER,"
                            + " note TEXT)",
                    "CREATE INDEX idx_appeals_status ON mc_appeals(status, id)",
                    "CREATE TABLE mc_reports ("
                            + " id INTEGER PRIMARY KEY AUTOINCREMENT,"
                            + " reporter_uuid TEXT NOT NULL,"
                            + " reporter_name TEXT NOT NULL,"
                            + " target_uuid TEXT NOT NULL,"
                            + " target_name TEXT NOT NULL,"
                            + " reason TEXT NOT NULL CHECK (length(reason) BETWEEN 1 AND 200),"
                            + " world TEXT, x INTEGER, y INTEGER, z INTEGER,"
                            + " status TEXT NOT NULL CHECK (status IN ('OPEN','CLAIMED','CLOSED')),"
                            + " assignee TEXT,"
                            + " resolution TEXT,"
                            + " created_at INTEGER NOT NULL,"
                            + " updated_at INTEGER NOT NULL)",
                    "CREATE INDEX idx_reports_status ON mc_reports(status, id)",
                    "CREATE INDEX idx_reports_target ON mc_reports(target_uuid, id)",
                    "CREATE TABLE mc_whitelist_requests ("
                            + " uuid TEXT PRIMARY KEY,"
                            + " name TEXT NOT NULL,"
                            + " requested_at INTEGER NOT NULL,"
                            + " status TEXT NOT NULL CHECK (status IN ('PENDING','APPROVED','DENIED')),"
                            + " decided_by TEXT,"
                            + " decided_at INTEGER)",
                    "CREATE TABLE mc_claims ("
                            + " world TEXT NOT NULL,"
                            + " cx INTEGER NOT NULL,"
                            + " cz INTEGER NOT NULL,"
                            + " owner_uuid TEXT NOT NULL,"
                            + " owner_name TEXT NOT NULL,"
                            + " flags TEXT NOT NULL DEFAULT '',"
                            + " created_at INTEGER NOT NULL,"
                            + " PRIMARY KEY (world, cx, cz))",
                    "CREATE INDEX idx_claims_owner ON mc_claims(owner_uuid)",
                    "CREATE TABLE mc_claim_trust ("
                            + " owner_uuid TEXT NOT NULL,"
                            + " trusted_uuid TEXT NOT NULL,"
                            + " trusted_name TEXT NOT NULL,"
                            + " PRIMARY KEY (owner_uuid, trusted_uuid))",
                    "CREATE TABLE mc_blocklog ("
                            + " id INTEGER PRIMARY KEY AUTOINCREMENT,"
                            + " world TEXT NOT NULL,"
                            + " x INTEGER NOT NULL, y INTEGER NOT NULL, z INTEGER NOT NULL,"
                            + " player_uuid TEXT,"
                            + " player_name TEXT NOT NULL,"
                            + " action TEXT NOT NULL CHECK (action IN ('BREAK','PLACE','CONTAINER')),"
                            + " block_data TEXT NOT NULL,"
                            + " created_at INTEGER NOT NULL,"
                            + " rolled_back INTEGER NOT NULL DEFAULT 0)",
                    "CREATE INDEX idx_blocklog_pos ON mc_blocklog(world, x, y, z, id)",
                    "CREATE INDEX idx_blocklog_player ON mc_blocklog(player_uuid, created_at)",
                    "CREATE INDEX idx_blocklog_created ON mc_blocklog(created_at)",
                    "CREATE TABLE mc_audit ("
                            + " id INTEGER PRIMARY KEY AUTOINCREMENT,"
                            + " actor TEXT NOT NULL,"
                            + " action TEXT NOT NULL,"
                            + " target TEXT NOT NULL DEFAULT '',"
                            + " detail TEXT NOT NULL DEFAULT '',"
                            + " created_at INTEGER NOT NULL)",
                    "CREATE INDEX idx_audit_created ON mc_audit(created_at)",
                    "CREATE INDEX idx_audit_target ON mc_audit(target, id)"
            ),
            // v11: economy - daily reward claims (one row per player per UTC day, so a day can never be claimed
            // twice), banknotes (a note is redeemed at most once, whatever happens to the paper item) and bounties held in
            // escrow until claimed or cancelled. Money itself still moves only through balances and eco_log.
            List.of(
                    "CREATE TABLE mc_daily_claims ("
                            + " uuid TEXT NOT NULL,"
                            + " day INTEGER NOT NULL,"
                            + " streak INTEGER NOT NULL CHECK (streak >= 1),"
                            + " amount INTEGER NOT NULL CHECK (amount >= 0),"
                            + " claimed_at INTEGER NOT NULL,"
                            + " PRIMARY KEY (uuid, day))",
                    "CREATE TABLE mc_banknotes ("
                            + " id TEXT PRIMARY KEY,"
                            + " issuer_uuid TEXT NOT NULL,"
                            + " amount INTEGER NOT NULL CHECK (amount > 0),"
                            + " created_at INTEGER NOT NULL,"
                            + " redeemed_by TEXT,"
                            + " redeemed_at INTEGER,"
                            + " CHECK ((redeemed_by IS NULL) = (redeemed_at IS NULL)))",
                    "CREATE TABLE mc_bounties ("
                            + " id INTEGER PRIMARY KEY AUTOINCREMENT,"
                            + " target_uuid TEXT NOT NULL,"
                            + " target_name TEXT NOT NULL,"
                            + " setter_uuid TEXT NOT NULL,"
                            + " setter_name TEXT NOT NULL,"
                            + " amount INTEGER NOT NULL CHECK (amount > 0),"
                            + " status TEXT NOT NULL CHECK (status IN ('OPEN','CLAIMED','CANCELLED')),"
                            + " created_at INTEGER NOT NULL,"
                            + " closed_by TEXT,"
                            + " closed_at INTEGER)",
                    "CREATE INDEX idx_bounties_target ON mc_bounties(target_uuid, status)"
            ),
            // v12: bank accounts, the auction house, the shared delivery box (items owed to a player,
            // collected with /collect), jobs, daily quests, progression counters and achievements, seasonal reward tracks,
            // crate keys and backpacks. Nothing here is deleted by a module being switched off.
            List.of(
                    "CREATE TABLE mc_bank ("
                            + " uuid TEXT PRIMARY KEY,"
                            + " balance INTEGER NOT NULL CHECK (balance >= 0),"
                            + " interest_day INTEGER NOT NULL)",
                    "CREATE TABLE mc_auctions ("
                            + " id INTEGER PRIMARY KEY AUTOINCREMENT,"
                            + " seller_uuid TEXT NOT NULL,"
                            + " seller_name TEXT NOT NULL,"
                            + " item TEXT NOT NULL,"
                            + " summary TEXT NOT NULL,"
                            + " kind TEXT NOT NULL CHECK (kind IN ('FIXED','BID')),"
                            + " price INTEGER NOT NULL CHECK (price > 0),"
                            + " bid INTEGER,"
                            + " bidder_uuid TEXT,"
                            + " bidder_name TEXT,"
                            + " status TEXT NOT NULL CHECK (status IN ('ACTIVE','SOLD','EXPIRED','CANCELLED')),"
                            + " created_at INTEGER NOT NULL,"
                            + " expires_at INTEGER NOT NULL,"
                            + " closed_at INTEGER,"
                            + " buyer_uuid TEXT,"
                            + " CHECK ((bid IS NULL) = (bidder_uuid IS NULL)))",
                    "CREATE INDEX idx_auctions_status ON mc_auctions(status, expires_at)",
                    "CREATE INDEX idx_auctions_seller ON mc_auctions(seller_uuid, status)",
                    "CREATE TABLE mc_deliveries ("
                            + " id INTEGER PRIMARY KEY AUTOINCREMENT,"
                            + " uuid TEXT NOT NULL,"
                            + " item TEXT NOT NULL,"
                            + " source TEXT NOT NULL,"
                            + " created_at INTEGER NOT NULL)",
                    "CREATE INDEX idx_deliveries_uuid ON mc_deliveries(uuid, id)",
                    "CREATE TABLE mc_jobs ("
                            + " uuid TEXT NOT NULL,"
                            + " job TEXT NOT NULL,"
                            + " xp INTEGER NOT NULL DEFAULT 0 CHECK (xp >= 0),"
                            + " joined_at INTEGER NOT NULL,"
                            + " PRIMARY KEY (uuid, job))",
                    "CREATE INDEX idx_jobs_top ON mc_jobs(job, xp DESC)",
                    "CREATE TABLE mc_quest_progress ("
                            + " uuid TEXT NOT NULL,"
                            + " day INTEGER NOT NULL,"
                            + " quest_id TEXT NOT NULL,"
                            + " progress INTEGER NOT NULL DEFAULT 0 CHECK (progress >= 0),"
                            + " completed_at INTEGER,"
                            + " PRIMARY KEY (uuid, day, quest_id))",
                    "CREATE TABLE mc_counters ("
                            + " uuid TEXT NOT NULL,"
                            + " counter TEXT NOT NULL,"
                            + " value INTEGER NOT NULL DEFAULT 0,"
                            + " PRIMARY KEY (uuid, counter))",
                    "CREATE TABLE mc_achievements ("
                            + " uuid TEXT NOT NULL,"
                            + " id TEXT NOT NULL,"
                            + " unlocked_at INTEGER NOT NULL,"
                            + " PRIMARY KEY (uuid, id))",
                    "CREATE TABLE mc_season_xp ("
                            + " season TEXT NOT NULL,"
                            + " uuid TEXT NOT NULL,"
                            + " xp INTEGER NOT NULL DEFAULT 0 CHECK (xp >= 0),"
                            + " PRIMARY KEY (season, uuid))",
                    "CREATE TABLE mc_season_claims ("
                            + " season TEXT NOT NULL,"
                            + " uuid TEXT NOT NULL,"
                            + " tier INTEGER NOT NULL,"
                            + " claimed_at INTEGER NOT NULL,"
                            + " PRIMARY KEY (season, uuid, tier))",
                    "CREATE TABLE mc_crate_keys ("
                            + " uuid TEXT NOT NULL,"
                            + " crate TEXT NOT NULL,"
                            + " count INTEGER NOT NULL CHECK (count >= 0),"
                            + " PRIMARY KEY (uuid, crate))",
                    "CREATE TABLE mc_backpacks ("
                            + " uuid TEXT PRIMARY KEY,"
                            + " items TEXT NOT NULL,"
                            + " updated_at INTEGER NOT NULL)"
            ),
            // v13: Discord community - tickets with forms/claims/transcripts/ratings, giveaways, suggestions,
            // starboard, events with RSVPs, applications, profiles, case notes, temporary voice rooms, role menus and the
            // audit trail of Discord-side staff actions. Every table is keyed by guild; nothing here is deleted except by
            // the explicit retention settings (ticket transcripts) or when a Discord object no longer exists (voice rooms).
            List.of(
                    "CREATE TABLE dc_tickets ("
                            + " id INTEGER PRIMARY KEY AUTOINCREMENT,"
                            + " guild_id TEXT NOT NULL,"
                            + " channel_id TEXT NOT NULL UNIQUE,"
                            + " owner_id TEXT NOT NULL,"
                            + " topic TEXT NOT NULL,"
                            + " answers TEXT NOT NULL DEFAULT '',"
                            + " status TEXT NOT NULL CHECK (status IN ('OPEN','CLOSED')),"
                            + " claimed_by TEXT,"
                            + " assigned_to TEXT,"
                            + " opened_at INTEGER NOT NULL,"
                            + " closed_at INTEGER,"
                            + " closed_by TEXT,"
                            + " transcript TEXT,"
                            + " rating INTEGER CHECK (rating IS NULL OR rating BETWEEN 1 AND 5))",
                    "CREATE INDEX idx_dc_tickets_guild ON dc_tickets(guild_id, status)",
                    "CREATE TABLE dc_giveaways ("
                            + " id INTEGER PRIMARY KEY AUTOINCREMENT,"
                            + " guild_id TEXT NOT NULL,"
                            + " channel_id TEXT NOT NULL,"
                            + " message_id TEXT,"
                            + " host_id TEXT NOT NULL,"
                            + " prize TEXT NOT NULL,"
                            + " winners INTEGER NOT NULL CHECK (winners BETWEEN 1 AND 20),"
                            + " required_role_id TEXT,"
                            + " linked_only INTEGER NOT NULL DEFAULT 0,"
                            + " ends_at INTEGER NOT NULL,"
                            + " status TEXT NOT NULL CHECK (status IN ('ACTIVE','ENDED','CANCELLED')),"
                            + " winner_ids TEXT NOT NULL DEFAULT '')",
                    "CREATE INDEX idx_dc_giveaways_due ON dc_giveaways(status, ends_at)",
                    "CREATE TABLE dc_giveaway_entries ("
                            + " giveaway_id INTEGER NOT NULL,"
                            + " user_id TEXT NOT NULL,"
                            + " PRIMARY KEY (giveaway_id, user_id))",
                    "CREATE TABLE dc_suggestions ("
                            + " id INTEGER PRIMARY KEY AUTOINCREMENT,"
                            + " guild_id TEXT NOT NULL,"
                            + " channel_id TEXT NOT NULL,"
                            + " message_id TEXT NOT NULL,"
                            + " author_id TEXT NOT NULL,"
                            + " text TEXT NOT NULL,"
                            + " status TEXT NOT NULL CHECK (status IN ('OPEN','APPROVED','DENIED','CONSIDERING','IMPLEMENTED')),"
                            + " decided_by TEXT,"
                            + " reason TEXT,"
                            + " created_at INTEGER NOT NULL)",
                    "CREATE TABLE dc_starboard ("
                            + " guild_id TEXT NOT NULL,"
                            + " message_id TEXT NOT NULL,"
                            + " star_message_id TEXT,"
                            + " stars INTEGER NOT NULL,"
                            + " PRIMARY KEY (guild_id, message_id))",
                    "CREATE TABLE dc_events ("
                            + " id INTEGER PRIMARY KEY AUTOINCREMENT,"
                            + " guild_id TEXT NOT NULL,"
                            + " channel_id TEXT NOT NULL,"
                            + " message_id TEXT,"
                            + " host_id TEXT NOT NULL,"
                            + " title TEXT NOT NULL,"
                            + " description TEXT NOT NULL DEFAULT '',"
                            + " starts_at INTEGER NOT NULL,"
                            + " reminded INTEGER NOT NULL DEFAULT 0,"
                            + " status TEXT NOT NULL CHECK (status IN ('SCHEDULED','CANCELLED')))",
                    "CREATE INDEX idx_dc_events_due ON dc_events(status, starts_at)",
                    "CREATE TABLE dc_event_rsvps ("
                            + " event_id INTEGER NOT NULL,"
                            + " user_id TEXT NOT NULL,"
                            + " answer TEXT NOT NULL CHECK (answer IN ('GOING','MAYBE','NO')),"
                            + " PRIMARY KEY (event_id, user_id))",
                    "CREATE TABLE dc_applications ("
                            + " id INTEGER PRIMARY KEY AUTOINCREMENT,"
                            + " guild_id TEXT NOT NULL,"
                            + " user_id TEXT NOT NULL,"
                            + " form TEXT NOT NULL,"
                            + " answers TEXT NOT NULL,"
                            + " status TEXT NOT NULL CHECK (status IN ('PENDING','INTERVIEW','ACCEPTED','DENIED')),"
                            + " reviewer_id TEXT,"
                            + " reason TEXT,"
                            + " created_at INTEGER NOT NULL,"
                            + " decided_at INTEGER)",
                    "CREATE INDEX idx_dc_applications ON dc_applications(guild_id, status)",
                    "CREATE TABLE dc_profiles ("
                            + " guild_id TEXT NOT NULL,"
                            + " user_id TEXT NOT NULL,"
                            + " bio TEXT NOT NULL DEFAULT '',"
                            + " show_minecraft INTEGER NOT NULL DEFAULT 1,"
                            + " PRIMARY KEY (guild_id, user_id))",
                    "CREATE TABLE dc_case_notes ("
                            + " id INTEGER PRIMARY KEY AUTOINCREMENT,"
                            + " guild_id TEXT NOT NULL,"
                            + " case_id INTEGER NOT NULL,"
                            + " author_id TEXT NOT NULL,"
                            + " note TEXT NOT NULL,"
                            + " created_at INTEGER NOT NULL)",
                    "CREATE INDEX idx_dc_case_notes ON dc_case_notes(guild_id, case_id)",
                    "CREATE TABLE dc_temp_voice ("
                            + " channel_id TEXT PRIMARY KEY,"
                            + " guild_id TEXT NOT NULL,"
                            + " owner_id TEXT NOT NULL,"
                            + " created_at INTEGER NOT NULL)",
                    "CREATE TABLE dc_role_menus ("
                            + " id INTEGER PRIMARY KEY AUTOINCREMENT,"
                            + " guild_id TEXT NOT NULL,"
                            + " title TEXT NOT NULL,"
                            + " exclusive INTEGER NOT NULL DEFAULT 0,"
                            + " roles TEXT NOT NULL DEFAULT '',"
                            + " channel_id TEXT,"
                            + " message_id TEXT)",
                    "CREATE TABLE dc_audit ("
                            + " id INTEGER PRIMARY KEY AUTOINCREMENT,"
                            + " guild_id TEXT NOT NULL,"
                            + " actor_id TEXT NOT NULL,"
                            + " action TEXT NOT NULL,"
                            + " target TEXT NOT NULL DEFAULT '',"
                            + " detail TEXT NOT NULL DEFAULT '',"
                            + " created_at INTEGER NOT NULL)",
                    "CREATE INDEX idx_dc_audit ON dc_audit(guild_id, id)"
            ),
            // v14: cross-platform services - link history and privacy, rank/team/permission sync, mirrored
            // punishments, player notifications, Minecraft feeds and payments started on Discord.
            List.of(
                    "CREATE TABLE mc_link_history ("
                            + " id INTEGER PRIMARY KEY AUTOINCREMENT,"
                            + " uuid TEXT NOT NULL,"
                            + " discord_id TEXT NOT NULL,"
                            + " action TEXT NOT NULL CHECK (action IN ('LINK','UNLINK','REPLACED','STAFF_UNLINK')),"
                            + " actor TEXT NOT NULL,"
                            + " created_at INTEGER NOT NULL)",
                    "CREATE INDEX idx_link_history_uuid ON mc_link_history(uuid, id)",
                    "CREATE INDEX idx_link_history_discord ON mc_link_history(discord_id, id)",
                    "CREATE TABLE mc_account_prefs ("
                            + " uuid TEXT PRIMARY KEY,"
                            + " show_card INTEGER NOT NULL DEFAULT 1,"
                            + " show_discord INTEGER NOT NULL DEFAULT 0,"
                            + " show_balance INTEGER)",
                    "CREATE TABLE dc_rank_links ("
                            + " id INTEGER PRIMARY KEY AUTOINCREMENT,"
                            + " guild_id TEXT NOT NULL,"
                            + " kind TEXT NOT NULL CHECK (kind IN ('RANK','TEAM')),"
                            + " mc_key TEXT NOT NULL,"
                            + " role_id TEXT NOT NULL,"
                            + " direction TEXT NOT NULL CHECK (direction IN ('TO_DISCORD','TO_MINECRAFT','BOTH')),"
                            + " UNIQUE (guild_id, kind, mc_key),"
                            + " UNIQUE (guild_id, role_id))",
                    "CREATE TABLE dc_rank_state ("
                            + " link_id INTEGER NOT NULL,"
                            + " uuid TEXT NOT NULL,"
                            + " discord_id TEXT NOT NULL,"
                            + " mc INTEGER NOT NULL,"
                            + " dc INTEGER NOT NULL,"
                            + " member INTEGER NOT NULL,"
                            + " gave_role INTEGER NOT NULL DEFAULT 0,"
                            + " PRIMARY KEY (link_id, uuid))",
                    "CREATE TABLE dc_role_permissions ("
                            + " guild_id TEXT NOT NULL,"
                            + " role_id TEXT NOT NULL,"
                            + " permission TEXT NOT NULL,"
                            + " PRIMARY KEY (guild_id, role_id, permission))",
                    "CREATE TABLE dc_mod_mirrors ("
                            + " id INTEGER PRIMARY KEY AUTOINCREMENT,"
                            + " origin TEXT NOT NULL CHECK (origin IN ('MINECRAFT','DISCORD')),"
                            + " kind TEXT NOT NULL CHECK (kind IN ('BAN','MUTE')),"
                            + " guild_id TEXT NOT NULL,"
                            + " discord_id TEXT NOT NULL,"
                            + " uuid TEXT NOT NULL,"
                            + " mc_case INTEGER NOT NULL,"
                            + " created_at INTEGER NOT NULL,"
                            + " lifted_at INTEGER)",
                    "CREATE INDEX idx_mod_mirrors_case ON dc_mod_mirrors(kind, mc_case)",
                    "CREATE TABLE dc_notify_prefs ("
                            + " discord_id TEXT NOT NULL,"
                            + " kind TEXT NOT NULL,"
                            + " enabled INTEGER NOT NULL,"
                            + " PRIMARY KEY (discord_id, kind))",
                    "CREATE TABLE dc_notify_settings ("
                            + " discord_id TEXT PRIMARY KEY,"
                            + " offline_only INTEGER NOT NULL DEFAULT 1,"
                            + " quiet_from INTEGER,"
                            + " quiet_to INTEGER)",
                    "CREATE TABLE dc_notify_queue ("
                            + " id INTEGER PRIMARY KEY AUTOINCREMENT,"
                            + " discord_id TEXT NOT NULL,"
                            + " kind TEXT NOT NULL,"
                            + " dedupe TEXT NOT NULL,"
                            + " body TEXT NOT NULL,"
                            + " created_at INTEGER NOT NULL,"
                            + " attempts INTEGER NOT NULL DEFAULT 0,"
                            + " sent_at INTEGER,"
                            + " UNIQUE (discord_id, dedupe))",
                    "CREATE TABLE mc_cursors ("
                            + " name TEXT PRIMARY KEY,"
                            + " value INTEGER NOT NULL)",
                    "CREATE TABLE dc_feeds ("
                            + " guild_id TEXT NOT NULL,"
                            + " kind TEXT NOT NULL,"
                            + " channel_id TEXT NOT NULL,"
                            + " PRIMARY KEY (guild_id, kind))",
                    "CREATE TABLE dc_payments ("
                            + " id INTEGER PRIMARY KEY AUTOINCREMENT,"
                            + " discord_id TEXT NOT NULL,"
                            + " from_uuid TEXT NOT NULL,"
                            + " to_uuid TEXT NOT NULL,"
                            + " cents INTEGER NOT NULL CHECK (cents > 0),"
                            + " created_at INTEGER NOT NULL)",
                    "CREATE INDEX idx_dc_payments ON dc_payments(from_uuid, created_at)"
            ),
            // v15: server profiles with their versions and undo, and the data of the mode modules (hearts, lives,
            // plots, islands, mines, factions, characters). Nothing here is deleted by a module being switched off.
            List.of(
                    "CREATE TABLE mc_profiles ("
                            + " id TEXT PRIMARY KEY,"
                            + " revision INTEGER NOT NULL,"
                            + " deleted INTEGER NOT NULL DEFAULT 0)",
                    "CREATE TABLE mc_profile_revisions ("
                            + " profile_id TEXT NOT NULL,"
                            + " revision INTEGER NOT NULL,"
                            + " body TEXT NOT NULL,"
                            + " actor TEXT NOT NULL,"
                            + " created_at INTEGER NOT NULL,"
                            + " PRIMARY KEY (profile_id, revision))",
                    "CREATE TABLE mc_profile_applies ("
                            + " id INTEGER PRIMARY KEY AUTOINCREMENT,"
                            + " profile_id TEXT NOT NULL,"
                            + " revision INTEGER NOT NULL,"
                            + " actor TEXT NOT NULL,"
                            + " applied_at INTEGER NOT NULL,"
                            + " undone_at INTEGER)",
                    "CREATE TABLE mc_profile_changes ("
                            + " apply_id INTEGER NOT NULL,"
                            + " key TEXT NOT NULL,"
                            + " before TEXT,"
                            + " after TEXT NOT NULL,"
                            + " PRIMARY KEY (apply_id, key))",
                    "CREATE TABLE mc_life_pools ("
                            + " mode TEXT NOT NULL CHECK (mode IN ('HEARTS','LIVES')),"
                            + " season TEXT NOT NULL,"
                            + " uuid TEXT NOT NULL,"
                            + " name TEXT NOT NULL,"
                            + " amount INTEGER NOT NULL CHECK (amount >= 0),"
                            + " kills INTEGER NOT NULL DEFAULT 0,"
                            + " out_at INTEGER,"
                            + " out_by TEXT NOT NULL DEFAULT '',"
                            + " regen_at INTEGER NOT NULL,"
                            + " PRIMARY KEY (mode, season, uuid))",
                    "CREATE TABLE mc_life_log ("
                            + " id INTEGER PRIMARY KEY AUTOINCREMENT,"
                            + " mode TEXT NOT NULL,"
                            + " season TEXT NOT NULL,"
                            + " reason TEXT NOT NULL,"
                            + " actor TEXT NOT NULL,"
                            + " target TEXT NOT NULL,"
                            + " amount INTEGER NOT NULL,"
                            + " created_at INTEGER NOT NULL)",
                    "CREATE INDEX idx_life_log ON mc_life_log(mode, season, target, id)",
                    "CREATE TABLE mc_heart_items ("
                            + " id TEXT PRIMARY KEY,"
                            + " season TEXT NOT NULL,"
                            + " made_by TEXT NOT NULL,"
                            + " created_at INTEGER NOT NULL,"
                            + " used_by TEXT,"
                            + " used_at INTEGER)",
                    "CREATE TABLE mc_mode_worlds ("
                            + " kind TEXT PRIMARY KEY CHECK (kind IN ('PLOTS','ISLANDS')),"
                            + " world TEXT NOT NULL,"
                            + " size INTEGER NOT NULL,"
                            + " gap INTEGER NOT NULL,"
                            + " created_at INTEGER NOT NULL)",
                    "CREATE TABLE mc_kept_inventories ("
                            + " uuid TEXT PRIMARY KEY,"
                            + " data TEXT NOT NULL,"
                            + " saved_at INTEGER NOT NULL)",
                    "CREATE TABLE mc_plots ("
                            + " px INTEGER NOT NULL,"
                            + " pz INTEGER NOT NULL,"
                            + " owner_uuid TEXT NOT NULL,"
                            + " owner_name TEXT NOT NULL,"
                            + " created_at INTEGER NOT NULL,"
                            + " PRIMARY KEY (px, pz))",
                    "CREATE TABLE mc_plot_trust ("
                            + " px INTEGER NOT NULL,"
                            + " pz INTEGER NOT NULL,"
                            + " uuid TEXT NOT NULL,"
                            + " name TEXT NOT NULL,"
                            + " PRIMARY KEY (px, pz, uuid))",
                    "CREATE TABLE mc_islands ("
                            + " id INTEGER PRIMARY KEY AUTOINCREMENT,"
                            + " owner_uuid TEXT NOT NULL,"
                            + " size INTEGER NOT NULL,"
                            + " locked INTEGER NOT NULL DEFAULT 0,"
                            + " level INTEGER NOT NULL DEFAULT 0,"
                            + " upgrades INTEGER NOT NULL DEFAULT 0,"
                            + " home TEXT NOT NULL,"
                            + " created_at INTEGER NOT NULL,"
                            + " deleted_at INTEGER)",
                    "CREATE TABLE mc_island_members ("
                            + " uuid TEXT PRIMARY KEY,"
                            + " island_id INTEGER NOT NULL,"
                            + " name TEXT NOT NULL,"
                            + " joined_at INTEGER NOT NULL)",
                    "CREATE TABLE mc_island_challenges ("
                            + " island_id INTEGER NOT NULL,"
                            + " challenge TEXT NOT NULL,"
                            + " done_by TEXT NOT NULL,"
                            + " done_at INTEGER NOT NULL,"
                            + " PRIMARY KEY (island_id, challenge))",
                    "CREATE TABLE mc_mines ("
                            + " name TEXT PRIMARY KEY,"
                            + " world TEXT NOT NULL,"
                            + " x1 INTEGER NOT NULL, y1 INTEGER NOT NULL, z1 INTEGER NOT NULL,"
                            + " x2 INTEGER NOT NULL, y2 INTEGER NOT NULL, z2 INTEGER NOT NULL,"
                            + " fill TEXT NOT NULL,"
                            + " rank TEXT NOT NULL DEFAULT '',"
                            + " minutes INTEGER NOT NULL DEFAULT 15,"
                            + " spawn TEXT NOT NULL)",
                    "CREATE TABLE mc_prison_ranks ("
                            + " uuid TEXT PRIMARY KEY,"
                            + " name TEXT NOT NULL,"
                            + " tier INTEGER NOT NULL DEFAULT 0,"
                            + " prestige INTEGER NOT NULL DEFAULT 0,"
                            + " updated_at INTEGER NOT NULL)",
                    "CREATE TABLE mc_factions ("
                            + " id INTEGER PRIMARY KEY,"
                            + " name TEXT NOT NULL COLLATE NOCASE UNIQUE,"
                            + " home TEXT NOT NULL DEFAULT '',"
                            + " created_at INTEGER NOT NULL)",
                    "CREATE TABLE mc_faction_members ("
                            + " uuid TEXT PRIMARY KEY,"
                            + " faction_id INTEGER NOT NULL,"
                            + " name TEXT NOT NULL,"
                            + " role TEXT NOT NULL CHECK (role IN ('LEADER','OFFICER','MEMBER')))",
                    "CREATE TABLE mc_faction_power ("
                            + " uuid TEXT PRIMARY KEY,"
                            + " power INTEGER NOT NULL,"
                            + " updated_at INTEGER NOT NULL)",
                    "CREATE TABLE mc_faction_land ("
                            + " world TEXT NOT NULL,"
                            + " cx INTEGER NOT NULL,"
                            + " cz INTEGER NOT NULL,"
                            + " faction_id INTEGER NOT NULL,"
                            + " PRIMARY KEY (world, cx, cz))",
                    "CREATE TABLE mc_faction_relations ("
                            + " from_id INTEGER NOT NULL,"
                            + " to_id INTEGER NOT NULL,"
                            + " kind TEXT NOT NULL CHECK (kind IN ('ALLY','ENEMY')),"
                            + " PRIMARY KEY (from_id, to_id))",
                    "CREATE TABLE mc_characters ("
                            + " id INTEGER PRIMARY KEY AUTOINCREMENT,"
                            + " uuid TEXT NOT NULL,"
                            + " name TEXT NOT NULL,"
                            + " age TEXT NOT NULL DEFAULT '',"
                            + " bio TEXT NOT NULL DEFAULT '',"
                            + " active INTEGER NOT NULL DEFAULT 0,"
                            + " created_at INTEGER NOT NULL)",
                    "CREATE INDEX idx_characters ON mc_characters(uuid)"
            ),
            // v16: friends, privacy choices, clans, and the roles and channels clans have on Discord. Parties are
            // not stored. A disbanded clan keeps its row (deleted_at) for a while; only live clans need a unique name and tag.
            List.of(
                    "CREATE TABLE mc_friends ("
                            + " a_uuid TEXT NOT NULL,"
                            + " b_uuid TEXT NOT NULL,"
                            + " created_at INTEGER NOT NULL,"
                            + " PRIMARY KEY (a_uuid, b_uuid),"
                            + " CHECK (a_uuid < b_uuid))",
                    "CREATE TABLE mc_friend_requests ("
                            + " from_uuid TEXT NOT NULL,"
                            + " to_uuid TEXT NOT NULL,"
                            + " created_at INTEGER NOT NULL,"
                            + " PRIMARY KEY (from_uuid, to_uuid))",
                    "CREATE TABLE mc_social_privacy ("
                            + " uuid TEXT NOT NULL,"
                            + " choice TEXT NOT NULL,"
                            + " value TEXT NOT NULL,"
                            + " PRIMARY KEY (uuid, choice))",
                    "CREATE TABLE mc_clans ("
                            + " id INTEGER PRIMARY KEY AUTOINCREMENT,"
                            + " name TEXT NOT NULL COLLATE NOCASE,"
                            + " tag TEXT NOT NULL COLLATE NOCASE,"
                            + " description TEXT NOT NULL DEFAULT '',"
                            + " flags TEXT NOT NULL DEFAULT '',"
                            + " bank INTEGER NOT NULL DEFAULT 0 CHECK (bank >= 0),"
                            + " xp INTEGER NOT NULL DEFAULT 0,"
                            + " kills INTEGER NOT NULL DEFAULT 0,"
                            + " created_at INTEGER NOT NULL,"
                            + " deleted_at INTEGER,"
                            + " roster TEXT NOT NULL DEFAULT '')",
                    "CREATE UNIQUE INDEX idx_clans_name ON mc_clans(name) WHERE deleted_at IS NULL",
                    "CREATE UNIQUE INDEX idx_clans_tag ON mc_clans(tag) WHERE deleted_at IS NULL",
                    "CREATE TABLE mc_clan_members ("
                            + " uuid TEXT PRIMARY KEY,"
                            + " clan_id INTEGER NOT NULL,"
                            + " name TEXT NOT NULL,"
                            + " role TEXT NOT NULL CHECK (role IN ('LEADER','OFFICER','MEMBER')),"
                            + " joined_at INTEGER NOT NULL)",
                    "CREATE INDEX idx_clan_members ON mc_clan_members(clan_id)",
                    "CREATE TABLE mc_clan_homes ("
                            + " clan_id INTEGER NOT NULL,"
                            + " name TEXT NOT NULL,"
                            + " place TEXT NOT NULL,"
                            + " PRIMARY KEY (clan_id, name))",
                    "CREATE TABLE mc_clan_log ("
                            + " id INTEGER PRIMARY KEY AUTOINCREMENT,"
                            + " clan_id INTEGER NOT NULL,"
                            + " actor TEXT NOT NULL,"
                            + " action TEXT NOT NULL,"
                            + " detail TEXT NOT NULL,"
                            + " created_at INTEGER NOT NULL)",
                    "CREATE INDEX idx_clan_log ON mc_clan_log(clan_id, id)",
                    "CREATE TABLE dc_clan_links ("
                            + " guild_id TEXT NOT NULL,"
                            + " clan_id INTEGER NOT NULL,"
                            + " role_id TEXT NOT NULL,"
                            + " channel_id TEXT NOT NULL DEFAULT '',"
                            + " created_at INTEGER NOT NULL,"
                            + " PRIMARY KEY (guild_id, clan_id))",
                    "CREATE TABLE dc_clan_roles ("
                            + " guild_id TEXT NOT NULL,"
                            + " clan_id INTEGER NOT NULL,"
                            + " discord_id TEXT NOT NULL,"
                            + " PRIMARY KEY (guild_id, clan_id, discord_id))"
            ),
            // v17: arenas, matches and server events
            List.of(
                    "CREATE TABLE mc_arenas ("
                            + " id INTEGER PRIMARY KEY AUTOINCREMENT,"
                            + " name TEXT NOT NULL COLLATE NOCASE UNIQUE,"
                            + " game TEXT NOT NULL,"
                            + " open INTEGER NOT NULL DEFAULT 0,"
                            + " data TEXT NOT NULL,"
                            + " dirty INTEGER NOT NULL DEFAULT 0,"
                            + " created_at INTEGER NOT NULL)",
                    "CREATE TABLE mc_match_kept ("
                            + " uuid TEXT PRIMARY KEY,"
                            + " data TEXT NOT NULL,"
                            + " place TEXT NOT NULL,"
                            + " saved_at INTEGER NOT NULL)",
                    "CREATE TABLE mc_matches ("
                            + " id INTEGER PRIMARY KEY AUTOINCREMENT,"
                            + " arena TEXT NOT NULL,"
                            + " game TEXT NOT NULL,"
                            + " winners TEXT NOT NULL,"
                            + " players INTEGER NOT NULL,"
                            + " seconds INTEGER NOT NULL,"
                            + " event_id INTEGER,"
                            + " created_at INTEGER NOT NULL)",
                    "CREATE TABLE mc_match_players ("
                            + " match_id INTEGER NOT NULL,"
                            + " uuid TEXT NOT NULL,"
                            + " name TEXT NOT NULL,"
                            + " place INTEGER NOT NULL,"
                            + " PRIMARY KEY (match_id, uuid))",
                    "CREATE INDEX idx_match_players ON mc_match_players(uuid)",
                    "CREATE TABLE mc_game_stats ("
                            + " uuid TEXT NOT NULL,"
                            + " game TEXT NOT NULL,"
                            + " played INTEGER NOT NULL DEFAULT 0,"
                            + " won INTEGER NOT NULL DEFAULT 0,"
                            + " best INTEGER NOT NULL DEFAULT 0,"
                            + " PRIMARY KEY (uuid, game))",
                    "CREATE TABLE mc_game_events ("
                            + " id INTEGER PRIMARY KEY AUTOINCREMENT,"
                            + " type TEXT NOT NULL,"
                            + " title TEXT NOT NULL,"
                            + " status TEXT NOT NULL,"
                            + " starts_at INTEGER NOT NULL,"
                            + " minutes INTEGER NOT NULL,"
                            + " repeat TEXT NOT NULL DEFAULT 'NONE',"
                            + " options TEXT NOT NULL DEFAULT '',"
                            + " prizes TEXT NOT NULL DEFAULT '',"
                            + " created_by TEXT NOT NULL,"
                            + " created_at INTEGER NOT NULL,"
                            + " ended_at INTEGER NOT NULL DEFAULT 0,"
                            + " result TEXT NOT NULL DEFAULT '')",
                    "CREATE INDEX idx_game_events ON mc_game_events(status)",
                    "CREATE TABLE mc_game_event_entries ("
                            + " event_id INTEGER NOT NULL,"
                            + " uuid TEXT NOT NULL,"
                            + " name TEXT NOT NULL,"
                            + " score INTEGER NOT NULL DEFAULT 0,"
                            + " joined_at INTEGER NOT NULL,"
                            + " PRIMARY KEY (event_id, uuid))",
                    "CREATE TABLE mc_play_rewards ("
                            + " id INTEGER PRIMARY KEY AUTOINCREMENT,"
                            + " source TEXT NOT NULL,"
                            + " uuid TEXT NOT NULL,"
                            + " label TEXT NOT NULL,"
                            + " reward TEXT NOT NULL,"
                            + " created_at INTEGER NOT NULL,"
                            + " UNIQUE (source, uuid, label, reward))",
                    "CREATE INDEX idx_play_rewards ON mc_play_rewards(uuid, created_at)",
                    "CREATE TABLE dc_event_posts ("
                            + " guild_id TEXT NOT NULL,"
                            + " event_id INTEGER NOT NULL,"
                            + " channel_id TEXT NOT NULL,"
                            + " message_id TEXT NOT NULL,"
                            + " shown TEXT NOT NULL,"
                            + " PRIMARY KEY (guild_id, event_id))"
            ),
            // v18: automations, custom commands, menus and bundles (their definitions are in files)
            List.of(
                    "CREATE TABLE mc_auto_rules ("
                            + " rule TEXT PRIMARY KEY,"
                            + " paused TEXT NOT NULL DEFAULT '',"
                            + " spec TEXT NOT NULL DEFAULT '',"
                            + " next_at INTEGER NOT NULL DEFAULT 0,"
                            + " last_at INTEGER NOT NULL DEFAULT 0,"
                            + " fails INTEGER NOT NULL DEFAULT 0)",
                    "CREATE TABLE mc_auto_players ("
                            + " source TEXT NOT NULL,"
                            + " uuid TEXT NOT NULL,"
                            + " last_at INTEGER NOT NULL,"
                            + " PRIMARY KEY (source, uuid))",
                    "CREATE TABLE mc_auto_runs ("
                            + " id INTEGER PRIMARY KEY AUTOINCREMENT,"
                            + " source TEXT NOT NULL,"
                            + " cause TEXT NOT NULL,"
                            + " player TEXT NOT NULL,"
                            + " result TEXT NOT NULL,"
                            + " detail TEXT NOT NULL,"
                            + " created_at INTEGER NOT NULL)",
                    "CREATE INDEX idx_auto_runs ON mc_auto_runs(source, id)",
                    "CREATE INDEX idx_auto_runs_time ON mc_auto_runs(created_at)",
                    "CREATE TABLE mc_auto_values ("
                            + " key TEXT PRIMARY KEY,"
                            + " value TEXT NOT NULL)"
            ),
            // v19: health, signals for staff, staff access and data requests (backups describe themselves in files)
            List.of(
                    "CREATE TABLE mc_health ("
                            + " at INTEGER PRIMARY KEY,"
                            + " tps REAL NOT NULL,"
                            + " mspt REAL NOT NULL,"
                            + " memory INTEGER NOT NULL,"
                            + " players INTEGER NOT NULL)",
                    "CREATE TABLE mc_health_days ("
                            + " day TEXT PRIMARY KEY,"
                            + " players INTEGER NOT NULL,"
                            + " fresh INTEGER NOT NULL,"
                            + " peak INTEGER NOT NULL,"
                            + " messages INTEGER NOT NULL,"
                            + " minutes INTEGER NOT NULL)",
                    "CREATE TABLE mc_ops_values ("
                            + " key TEXT PRIMARY KEY,"
                            + " value TEXT NOT NULL)",
                    "CREATE TABLE mc_signals ("
                            + " id INTEGER PRIMARY KEY AUTOINCREMENT,"
                            + " kind TEXT NOT NULL,"
                            + " subject TEXT NOT NULL,"
                            + " text TEXT NOT NULL,"
                            + " status TEXT NOT NULL CHECK (status IN ('NOTE','OPEN','HANDLED','DISMISSED')),"
                            + " decided_by TEXT NOT NULL DEFAULT '',"
                            + " note TEXT NOT NULL DEFAULT '',"
                            + " created_at INTEGER NOT NULL,"
                            + " decided_at INTEGER NOT NULL DEFAULT 0)",
                    "CREATE INDEX idx_signals ON mc_signals(kind, subject, created_at)",
                    "CREATE TABLE mc_staff_access ("
                            + " uuid TEXT PRIMARY KEY,"
                            + " name TEXT NOT NULL,"
                            + " powers TEXT NOT NULL,"
                            + " since INTEGER NOT NULL,"
                            + " last_seen INTEGER NOT NULL,"
                            + " reviewed_powers TEXT NOT NULL DEFAULT '',"
                            + " reviewed_by TEXT NOT NULL DEFAULT '',"
                            + " reviewed_at INTEGER NOT NULL DEFAULT 0)",
                    "CREATE TABLE mc_action_reviews ("
                            + " audit_id INTEGER PRIMARY KEY,"
                            + " reviewer TEXT NOT NULL,"
                            + " note TEXT NOT NULL DEFAULT '',"
                            + " created_at INTEGER NOT NULL)",
                    "CREATE TABLE mc_address_marks ("
                            + " mark TEXT NOT NULL,"
                            + " uuid TEXT NOT NULL,"
                            + " seen_at INTEGER NOT NULL,"
                            + " PRIMARY KEY (mark, uuid))",
                    "CREATE TABLE mc_data_requests ("
                            + " id INTEGER PRIMARY KEY AUTOINCREMENT,"
                            + " kind TEXT NOT NULL CHECK (kind IN ('EXPORT','DELETE')),"
                            + " uuid TEXT NOT NULL,"
                            + " name TEXT NOT NULL,"
                            + " discord_id TEXT NOT NULL,"
                            + " status TEXT NOT NULL CHECK (status IN ('OPEN','APPROVED','DONE','DENIED','WITHDRAWN')),"
                            + " note TEXT NOT NULL DEFAULT '',"
                            + " decided_by TEXT NOT NULL DEFAULT '',"
                            + " created_at INTEGER NOT NULL,"
                            + " decided_at INTEGER NOT NULL DEFAULT 0)"
            ),
            // v20: permission groups with timed members, and chest shops
            List.of(
                    "CREATE TABLE mc_groups ("
                            + " name TEXT PRIMARY KEY,"
                            + " weight INTEGER NOT NULL DEFAULT 0,"
                            + " prefix TEXT NOT NULL DEFAULT '',"
                            + " suffix TEXT NOT NULL DEFAULT '',"
                            + " parents TEXT NOT NULL DEFAULT '',"
                            + " everyone INTEGER NOT NULL DEFAULT 0,"
                            + " created_at INTEGER NOT NULL)",
                    "CREATE TABLE mc_group_rules ("
                            + " group_name TEXT NOT NULL REFERENCES mc_groups(name) ON DELETE CASCADE,"
                            + " node TEXT NOT NULL,"
                            + " world TEXT NOT NULL DEFAULT '',"
                            + " allow INTEGER NOT NULL DEFAULT 1,"
                            + " PRIMARY KEY (group_name, node, world))",
                    "CREATE TABLE mc_group_members ("
                            + " uuid TEXT NOT NULL,"
                            + " name TEXT NOT NULL,"
                            + " group_name TEXT NOT NULL REFERENCES mc_groups(name) ON DELETE CASCADE,"
                            + " given_by TEXT NOT NULL,"
                            + " reason TEXT NOT NULL DEFAULT '',"
                            + " given_at INTEGER NOT NULL,"
                            + " expires_at INTEGER NOT NULL DEFAULT 0,"
                            + " PRIMARY KEY (uuid, group_name))",
                    "CREATE TABLE mc_group_log ("
                            + " id INTEGER PRIMARY KEY AUTOINCREMENT,"
                            + " uuid TEXT NOT NULL,"
                            + " name TEXT NOT NULL,"
                            + " in_group TEXT NOT NULL,"
                            + " action TEXT NOT NULL,"
                            + " actor TEXT NOT NULL,"
                            + " detail TEXT NOT NULL DEFAULT '',"
                            + " expires_at INTEGER NOT NULL DEFAULT 0,"
                            + " created_at INTEGER NOT NULL)",
                    "CREATE INDEX idx_group_log ON mc_group_log(uuid, id)",
                    "CREATE TABLE mc_chest_shops ("
                            + " id INTEGER PRIMARY KEY AUTOINCREMENT,"
                            + " owner_uuid TEXT NOT NULL,"
                            + " owner_name TEXT NOT NULL,"
                            + " world TEXT NOT NULL,"
                            + " x INTEGER NOT NULL,"
                            + " y INTEGER NOT NULL,"
                            + " z INTEGER NOT NULL,"
                            + " sign_x INTEGER NOT NULL,"
                            + " sign_y INTEGER NOT NULL,"
                            + " sign_z INTEGER NOT NULL,"
                            + " item TEXT NOT NULL,"
                            + " label TEXT NOT NULL,"
                            + " amount INTEGER NOT NULL CHECK (amount BETWEEN 1 AND 64),"
                            + " sell_cents INTEGER NOT NULL DEFAULT 0 CHECK (sell_cents >= 0),"
                            + " buy_cents INTEGER NOT NULL DEFAULT 0 CHECK (buy_cents >= 0),"
                            + " created_at INTEGER NOT NULL,"
                            + " UNIQUE (world, x, y, z))",
                    "CREATE TABLE mc_chest_sales ("
                            + " id INTEGER PRIMARY KEY AUTOINCREMENT,"
                            + " shop_id INTEGER NOT NULL,"
                            + " owner_uuid TEXT NOT NULL,"
                            + " other_uuid TEXT NOT NULL,"
                            + " other_name TEXT NOT NULL,"
                            + " kind TEXT NOT NULL CHECK (kind IN ('SOLD','BOUGHT')),"
                            + " label TEXT NOT NULL,"
                            + " items INTEGER NOT NULL,"
                            + " cents INTEGER NOT NULL,"
                            + " tax INTEGER NOT NULL DEFAULT 0,"
                            + " told INTEGER NOT NULL DEFAULT 0,"
                            + " created_at INTEGER NOT NULL)",
                    "CREATE INDEX idx_chest_sales ON mc_chest_sales(owner_uuid, id)",
                    "CREATE TABLE mc_shop_holds ("
                            + " id INTEGER PRIMARY KEY AUTOINCREMENT,"
                            + " uuid TEXT NOT NULL,"
                            + " item TEXT NOT NULL,"
                            + " created_at INTEGER NOT NULL)"
            ),
            // v21: the hub, its figures, where players came from and the endless parkour
            List.of(
                    "CREATE TABLE mc_hub ("
                            + " key TEXT PRIMARY KEY,"
                            + " value TEXT NOT NULL)",
                    "CREATE TABLE mc_hub_npcs ("
                            + " id TEXT PRIMARY KEY,"
                            + " look TEXT NOT NULL,"
                            + " action TEXT NOT NULL,"
                            + " name TEXT NOT NULL,"
                            + " about TEXT NOT NULL DEFAULT '',"
                            + " place TEXT NOT NULL,"
                            + " pad INTEGER NOT NULL DEFAULT -1,"
                            + " hidden INTEGER NOT NULL DEFAULT 0)",
                    "CREATE TABLE mc_hub_places ("
                            + " uuid TEXT PRIMARY KEY,"
                            + " place TEXT NOT NULL)",
                    "CREATE TABLE mc_hub_runs ("
                            + " uuid TEXT PRIMARY KEY,"
                            + " name TEXT NOT NULL,"
                            + " best INTEGER NOT NULL DEFAULT 0,"
                            + " best_at INTEGER NOT NULL DEFAULT 0,"
                            + " runs INTEGER NOT NULL DEFAULT 0,"
                            + " jumps INTEGER NOT NULL DEFAULT 0)",
                    "CREATE TABLE mc_hub_blocks ("
                            + " world TEXT NOT NULL,"
                            + " x INTEGER NOT NULL,"
                            + " y INTEGER NOT NULL,"
                            + " z INTEGER NOT NULL,"
                            + " PRIMARY KEY (world, x, y, z))"
            ),
            // v22: several game worlds on one server, their switches and rules, and what players have in each
            List.of(
                    "CREATE TABLE mc_worlds ("
                            + " id TEXT PRIMARY KEY,"
                            + " name TEXT NOT NULL,"
                            + " kind TEXT NOT NULL,"
                            + " world TEXT NOT NULL,"
                            + " removed INTEGER NOT NULL DEFAULT 0,"
                            + " created_at INTEGER NOT NULL)",
                    "CREATE TABLE mc_world_options ("
                            + " world_id TEXT NOT NULL,"
                            + " key TEXT NOT NULL,"
                            + " value TEXT NOT NULL,"
                            + " PRIMARY KEY (world_id, key))",
                    "CREATE TABLE mc_world_items ("
                            + " uuid TEXT NOT NULL,"
                            + " world_id TEXT NOT NULL,"
                            + " data TEXT NOT NULL,"
                            + " ender TEXT NOT NULL,"
                            + " place TEXT NOT NULL DEFAULT '',"
                            + " bed TEXT NOT NULL DEFAULT '',"
                            + " saved_at INTEGER NOT NULL,"
                            + " PRIMARY KEY (uuid, world_id))"
            ),
            // v23: the plugin's own name in what was saved before it was called Cubora. Worlds made before keep their name.
            List.of(
                    "UPDATE OR REPLACE mc_group_rules SET node = 'cubora.' || substr(node, 10) WHERE node LIKE 'minecord.%'",
                    "UPDATE OR REPLACE dc_role_permissions SET permission = 'cubora.' || substr(permission, 10) WHERE permission LIKE 'minecord.%'",
                    "UPDATE mc_audit SET actor = 'cubora' WHERE actor = 'minecord'",
                    "UPDATE mc_audit SET actor = 'cubora-sync' WHERE actor = 'minecord-sync'",
                    newName("module_settings", "value"),
                    newName("mc_world_options", "value"),
                    newName("mc_profile_revisions", "body")
            ),
            // v24: password login on servers that do not check Minecraft accounts. Only hashes, never the password.
            List.of(
                    "CREATE TABLE mc_passwords ("
                            + " key TEXT PRIMARY KEY,"
                            + " name TEXT NOT NULL,"
                            + " uuid TEXT NOT NULL,"
                            + " hash TEXT NOT NULL,"
                            + " set_at INTEGER NOT NULL)"
            ),
            // v25: how the roads of a plot world look. Worlds made before keep their plain ones.
            List.of("ALTER TABLE mc_mode_worlds ADD COLUMN style INTEGER NOT NULL DEFAULT 0"),
            // v26: a name with special rights that registered before the owner confirmed it, see LoginStore.
            List.of("ALTER TABLE mc_passwords ADD COLUMN rights INTEGER NOT NULL DEFAULT 0"),
            // v27: votes of Discord members on settings of the Minecraft server
            List.of(
                    "CREATE TABLE dc_setting_votes ("
                            + " id INTEGER PRIMARY KEY AUTOINCREMENT,"
                            + " guild_id TEXT NOT NULL,"
                            + " channel_id TEXT NOT NULL,"
                            + " message_id TEXT NOT NULL,"
                            + " topic TEXT NOT NULL,"
                            + " world TEXT NOT NULL,"
                            + " wanted INTEGER NOT NULL,"
                            + " auto INTEGER NOT NULL,"
                            + " ends_at INTEGER NOT NULL,"
                            + " status TEXT NOT NULL,"
                            + " started_by TEXT NOT NULL)",
                    "CREATE TABLE dc_setting_vote_answers ("
                            + " vote_id INTEGER NOT NULL,"
                            + " discord_id TEXT NOT NULL,"
                            + " yes INTEGER NOT NULL,"
                            + " PRIMARY KEY (vote_id, discord_id))"
            )
    );

    private static String newName(String table, String column) {
        String placeholders = "replace(" + column + ", '%minecord_', '%cubora_')";
        String worldsAside = "replace(" + placeholders + ", 'minecord_', char(1))";
        String renamed = "replace(replace(replace(" + worldsAside + ", 'minecord', 'cubora'), 'Minecord', 'Cubora'), 'MineCord', 'Cubora')";
        return "UPDATE " + table + " SET " + column + " = replace(" + renamed + ", char(1), 'minecord_') WHERE " + column + " LIKE '%minecord%'";
    }

    static int latestVersion() {
        return STEPS.size();
    }
}
