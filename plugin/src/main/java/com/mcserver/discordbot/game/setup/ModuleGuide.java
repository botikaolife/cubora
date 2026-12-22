package com.mcserver.discordbot.game.setup;

import com.mcserver.discordbot.game.help.HelpTopics;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

/**
 * What the {@code /setup} module page tells an admin about one Minecraft module: its commands, the
 * {@code config.yml} values that tune it, the permissions that change its behaviour and the data it keeps when it
 * is switched off. No Minecraft types, so it is unit tested without a server.
 *
 * <p>Nothing here is a setting: tuning numbers still live under {@code gameplay:} in {@code config.yml} (decision
 * recorded in STATUS, item 10a) and the page shows them read-only. {@code ModuleGuideTest} checks every command,
 * config key, permission node and table named here against the real plugin.yml, config.yml and migrations, so the
 * page cannot drift from the code.
 */
public final class ModuleGuide {

    /**
     * @param moduleId    the module this describes
     * @param configKeys  keys under {@code gameplay.} in config.yml that tune the module (never the on/off switch)
     * @param permissions permission nodes declared in plugin.yml that change how the module behaves
     * @param patterns    permission patterns that are not single nodes (for example {@code minecord.homes.<n>})
     * @param data        what is stored, as {@code table, plain description}; empty when nothing is stored
     * @param note        one extra sentence, or null
     */
    public record Guide(String moduleId, List<String> configKeys, List<String> permissions, List<String> patterns,
                        List<Data> data, String note) {

        /** Commands of this module, with a leading slash, in the order the {@code /help} topics list them. */
        public List<String> commands() {
            List<String> out = new ArrayList<>();
            for (HelpTopics.Topic topic : HelpTopics.all()) {
                for (HelpTopics.Entry entry : topic.entries()) {
                    if (moduleId.equals(entry.module()) && !out.contains("/" + entry.command())) out.add("/" + entry.command());
                }
            }
            return out;
        }
    }

    /** One thing a module stores: the SQLite table and what it holds. */
    public record Data(String table, String what) { }

    private static final List<String> TELEPORT_PERMS = List.of(
            "minecord.teleport.bypass-warmup", "minecord.teleport.bypass-cooldown", "minecord.teleport.unsafe");
    private static final String WARMUP = "teleport.warmup-seconds";

    private static final Map<String, Guide> GUIDES = Map.ofEntries(
            Map.entry("homes", new Guide("homes",
                    List.of("homes.default-limit", "homes.gui", "homes.blocked-worlds", "teleport.cooldowns.home", WARMUP),
                    concat(List.of("minecord.homes.unlimited", "minecord.homes.bypass-worlds"), TELEPORT_PERMS),
                    List.of("minecord.homes.<n> raises the home limit to n"),
                    List.of(new Data("homes", "every player's saved homes")),
                    null)),
            Map.entry("warps", new Guide("warps",
                    List.of("warps.gui", "warps.max", "warps.per-warp-permission", "teleport.cooldowns.warp", WARMUP),
                    concat(List.of("minecord.warp.set"), TELEPORT_PERMS),
                    List.of("minecord.warp.<name> per warp, only while warps.per-warp-permission is true"),
                    List.of(new Data("warps", "the server warps")),
                    null)),
            Map.entry("spawn", new Guide("spawn",
                    List.of("spawn.on-first-join", "spawn.on-respawn", "teleport.cooldowns.spawn", WARMUP),
                    concat(List.of("minecord.setspawn"), TELEPORT_PERMS),
                    List.of(),
                    List.of(new Data("server_locations", "the spawn point")),
                    null)),
            Map.entry("tpa", new Guide("tpa",
                    List.of("tpa.request-timeout-seconds", "tpa.request-cooldown-seconds", "teleport.cooldowns.tpa", WARMUP),
                    TELEPORT_PERMS,
                    List.of(),
                    List.of(),
                    "Requests live in memory only, so there is nothing stored to keep.")),
            Map.entry("rtp", new Guide("rtp",
                    List.of("rtp.worlds", "rtp.min-radius", "rtp.max-radius", "rtp.center-x", "rtp.center-z", "rtp.cost",
                            "teleport.cooldowns.rtp", WARMUP),
                    concat(List.of("minecord.rtp.free"), TELEPORT_PERMS),
                    List.of(),
                    List.of(),
                    "Nothing is stored. The cost is only charged while the economy module is on.")),
            Map.entry("economy", new Guide("economy",
                    List.of("economy.currency-symbol", "economy.starting-balance", "economy.min-payment", "economy.pay-requires-online"),
                    List.of("minecord.balance.others", "minecord.eco", "minecord.eco.log"),
                    List.of(),
                    List.of(new Data("balances", "every player's balance"), new Data("eco_log", "the money ledger")),
                    "While it is off, trade money is refused and paid kits report the balance as unavailable.")),
            Map.entry("trade", new Guide("trade",
                    List.of("trade.request-timeout-seconds", "trade.countdown-seconds", "trade.max-distance"),
                    List.of("minecord.trade.bypass-distance"),
                    List.of(),
                    List.of(new Data("trade_log", "completed trades"), new Data("trade_escrow", "items offered in an open trade")),
                    "Open trades return their items when the module is switched off.")),
            Map.entry("kits", new Guide("kits",
                    List.of(),
                    List.of("minecord.kit.free", "minecord.kit.bypass-cooldown", "minecord.kit.bypass-rank", "minecord.kitreset"),
                    List.of("minecord.kit.<name> per kit that asks for a permission"),
                    List.of(new Data("kit_claims", "who claimed which kit and when")),
                    "The kits themselves, their items, prices and cooldowns are in kits.yml. A kit can ask for a minimum rank with rank: (ranks are in ranks.yml, see /ranks).")),
            Map.entry("stats", new Guide("stats",
                    List.of(),
                    List.of("minecord.profile.others"),
                    List.of(),
                    List.of(new Data("player_stats", "playtime, logins, kills, deaths and blocks")),
                    "Counters are flushed when the module is switched off.")),
            Map.entry("moderation", new Guide("moderation",
                    List.of("moderation.default-mute-minutes", "moderation.muted-blocked-commands",
                            "moderation.frozen-allowed-commands"),
                    List.of("minecord.mute", "minecord.unmute", "minecord.warn", "minecord.punishments",
                            "minecord.punishments.revoke", "minecord.freeze", "minecord.unfreeze", "minecord.mod.exempt"),
                    List.of(),
                    List.of(new Data("mc_punishments", "every mute and warning, never deleted, only lifted")),
                    "A freeze is kept in memory only: it holds through a relog and ends with /unfreeze, switching the module off or a restart. While the module is off nobody is muted or frozen and the moderation commands say so; mutes and warnings on record are kept and apply again when it is switched back on.")),
            Map.entry("activity", new Guide("activity",
                    List.of("activity.kinds", "activity.private-commands", "activity.retention-days"),
                    List.of("minecord.activity"),
                    List.of(),
                    List.of(new Data("mc_activity", "joins, quits, deaths and, if switched on, typed commands, kept for the retention days")),
                    "Typed commands are not logged unless config.yml lists command in activity.kinds, and private commands such as /msg and /login never keep their arguments. Rows older than the retention are removed while the module is on; switching it off stops new rows and removes none.")),
            Map.entry("announcements", new Guide("announcements",
                    List.of("announcements.interval-seconds", "announcements.mode", "announcements.messages"),
                    List.of("minecord.announcements"),
                    List.of(),
                    List.of(),
                    "The list is empty until you add messages in config.yml, so a server that switches this on sends nothing yet. Each message is plain text or a section with text, permission and worlds; a message that cannot be read is skipped and named in the console, never shown to everyone. A message is sent as written, with no prefix. The rotation lives in memory and starts again on a restart.")),
            Map.entry("protection", new Guide("protection",
                    List.of("protection.radius", "protection.worlds", "protection.actions"),
                    List.of("minecord.protection", "minecord.protection.bypass"),
                    List.of(),
                    List.of(),
                    "This is spawn protection only, not a claim system: it stops players without minecord.protection.bypass from breaking, placing or using blocks (as listed in actions) within radius blocks of the world spawn, on x and z at every height. Explosions, pistons, fluids, mobs, item frames, armour stands, vehicles and PvP are not covered. Move the zone with /setworldspawn. Nothing is stored, so switching it off deletes nothing.")),
            Map.entry("adminutils", new Guide("adminutils",
                    List.of(),
                    List.of("minecord.adminutils.invsee.modify"),
                    List.of("minecord.adminutils.<command> to use a command, minecord.adminutils.<command>.others to use it on someone else"),
                    List.of(),
                    "Each command also has its own switch, adminutils.<command>, in /settings. God mode lasts until it is toggled off, the player leaves or the module is switched off. Nothing is stored.")),
            Map.entry("social", new Guide("social",
                    List.of(),
                    List.of("minecord.social.msg.bypass", "minecord.social.ignore.exempt", "minecord.social.nick.colour", "minecord.social.nick.others"),
                    List.of(),
                    List.of(new Data("mc_ignores", "who ignores whom"), new Data("mc_nicknames", "nicknames")),
                    "Private messages, ignoring, nicknames and social spy each have their own switch in /settings. Social spy and /msgtoggle last for the session.")),
            Map.entry("mail", new Guide("mail",
                    List.of(),
                    List.of("minecord.mail.send"),
                    List.of(),
                    List.of(new Data("mc_mail", "mail waiting in inboxes")),
                    "Mail older than mail.expiry-days is removed when the module starts; switching it off removes nothing.")),
            Map.entry("chat", new Guide("chat",
                    List.of(),
                    List.of("minecord.chat.colour", "minecord.chat.channel"),
                    List.of(),
                    List.of(),
                    "Off by default. The format, colours and local radius are in /settings. Nothing is stored; switched off, chat looks like vanilla again.")),
            Map.entry("chatfilter", new Guide("chatfilter",
                    List.of("chatfilter.blocked-words"),
                    List.of("minecord.chatfilter.bypass"),
                    List.of(),
                    List.of(),
                    "Off by default. Words, capitals, links and spam each have their own switch in /settings. Nothing is stored.")),
            Map.entry("visuals", new Guide("visuals",
                    List.of(),
                    List.of(),
                    List.of(),
                    List.of(),
                    "Off by default. Set visuals.motd, visuals.tab-header and visuals.tab-footer with /settings; an empty value leaves that part alone.")),
            Map.entry("staff", new Guide("staff",
                    List.of(),
                    List.of("minecord.staff.vanish.see", "minecord.staff.maintenance.bypass", "minecord.staff.whitelist", "minecord.staff.chat"),
                    List.of(),
                    List.of(new Data("mc_whitelist_requests", "players refused by the whitelist and the decisions"),
                            new Data("mc_audit", "maintenance, restart and whitelist decisions")),
                    "Vanish and staff-chat mode last for the session. While the module is off, maintenance is not enforced (its stored value is kept) and a planned restart is cancelled.")),
            Map.entry("reports", new Guide("reports",
                    List.of(),
                    List.of("minecord.reports.staff"),
                    List.of(),
                    List.of(new Data("mc_reports", "every report with its place, handler and resolution")),
                    "Reports are closed, never deleted. Works better with moderation on.")),
            Map.entry("appeals", new Guide("appeals",
                    List.of(),
                    List.of("minecord.appeals.review"),
                    List.of(),
                    List.of(new Data("mc_appeals", "appeals and their decisions")),
                    "Needs moderation: it cannot be switched on while moderation is off, and moderation cannot be switched off while it is on. Accepting an appeal lifts the punishment.")),
            Map.entry("claims", new Guide("claims",
                    List.of(),
                    List.of("minecord.claims.unlimited", "minecord.claims.bypass", "minecord.claims.admin"),
                    List.of(),
                    List.of(new Data("mc_claims", "claimed chunks and their flags"), new Data("mc_claim_trust", "who is trusted by whom")),
                    "Off by default. While it is off nothing is protected; every claim is kept and protects again when it is switched on.")),
            Map.entry("blocklog", new Guide("blocklog",
                    List.of(),
                    List.of("minecord.blocklog", "minecord.blocklog.rollback"),
                    List.of(),
                    List.of(new Data("mc_blocklog", "block breaks, places and container opens, kept for the retention days")),
                    "Off by default. A rollback always shows a preview first and needs /blocklog confirm; it never overwrites a block that changed again since. Rollbacks are audited.")),
            Map.entry("rewards", new Guide("rewards",
                    List.of(),
                    List.of("minecord.daily"),
                    List.of(),
                    List.of(new Data("mc_daily_claims", "one row per player per day claimed, with the streak and amount"),
                            new Data("eco_log", "the DAILY payments")),
                    "Needs the economy module. Days change at midnight UTC; missing a day starts the streak again. Amounts are in /settings.")),
            Map.entry("banknotes", new Guide("banknotes",
                    List.of(),
                    List.of("minecord.banknote", "minecord.banknote.redeem"),
                    List.of(),
                    List.of(new Data("mc_banknotes", "every note written, and who cashed it"),
                            new Data("eco_log", "NOTE_WITHDRAW and NOTE_REDEEM lines")),
                    "Needs the economy module. A note can be cashed once; copies of the paper are worthless. While the module is off, notes keep their value but cannot be cashed.")),
            Map.entry("shop", new Guide("shop",
                    List.of("shop.items"),
                    List.of("minecord.shop", "minecord.shop.sell"),
                    List.of(),
                    List.of(new Data("eco_log", "SHOP_BUY and SHOP_SELL lines")),
                    "Needs the economy module. Prices come from gameplay.shop.items in config.yml (/minecord reload applies them); buying, selling and the sell tax are in /settings.")),
            Map.entry("bounties", new Guide("bounties",
                    List.of(),
                    List.of("minecord.bounty.set", "minecord.bounty.claim", "minecord.bounty.exempt"),
                    List.of(),
                    List.of(new Data("mc_bounties", "every bounty, open or closed, with who claimed or cancelled it"),
                            new Data("eco_log", "BOUNTY_SET, BOUNTY_CLAIM and BOUNTY_REFUND lines")),
                    "Needs the economy module. Bounty money is held until claimed or cancelled; while the module is off it stays held and nobody can claim it.")),
            Map.entry("bank", new Guide("bank",
                    List.of(),
                    List.of("minecord.bank"),
                    List.of(),
                    List.of(new Data("mc_bank", "bank balances and the last day interest was paid"),
                            new Data("eco_log", "BANK_DEPOSIT, BANK_WITHDRAW and BANK_INTEREST lines")),
                    "Needs the economy module. Interest is paid when an account is next used, for at most 30 missed days. While the module is off, bank money is kept but cannot be moved.")),
            Map.entry("auction", new Guide("auction",
                    List.of(),
                    List.of("minecord.auction.sell", "minecord.auction.buy", "minecord.auction.admin"),
                    List.of(),
                    List.of(new Data("mc_auctions", "every listing, its bids and how it ended"),
                            new Data("mc_deliveries", "items waiting for /collect"),
                            new Data("eco_log", "AUCTION_* lines")),
                    "Needs the economy module. While it is off, listings stay open and are settled when it is switched on again; nothing is lost.")),
            Map.entry("jobs", new Guide("jobs",
                    List.of("jobs.pay"),
                    List.of("minecord.jobs"),
                    List.of(),
                    List.of(new Data("mc_jobs", "each player's jobs and xp"),
                            new Data("eco_log", "JOB_PAY lines (one per player every 10 seconds of work)")),
                    "Needs the economy module. Pay lines are in gameplay.jobs.pay; limits and anti-farming switches are in /settings.")),
            Map.entry("quests", new Guide("quests",
                    List.of("quests.pool"),
                    List.of("minecord.quests"),
                    List.of(),
                    List.of(new Data("mc_quest_progress", "quest progress per player and day"),
                            new Data("eco_log", "QUEST payments")),
                    "Needs the economy module. The quest pool is gameplay.quests.pool; each player gets quests.per-day of them every UTC day.")),
            Map.entry("achievements", new Guide("achievements",
                    List.of(),
                    List.of("minecord.achievements"),
                    List.of(),
                    List.of(new Data("mc_achievements", "unlocked achievements"),
                            new Data("mc_counters", "progress counters (kept even while the module is off)")),
                    "Needs the economy module. Progress keeps counting while it is off, so switching it on later unlocks what players already earned.")),
            Map.entry("seasons", new Guide("seasons",
                    List.of("seasons.tiers"),
                    List.of("minecord.season"),
                    List.of(),
                    List.of(new Data("mc_season_xp", "season XP per season and player"),
                            new Data("mc_season_claims", "claimed tiers")),
                    "Needs the economy module. Rename the season in /settings (seasons.season) to start a new one; old seasons are kept.")),
            Map.entry("crates", new Guide("crates",
                    List.of("crates.rewards"),
                    List.of("minecord.crates.open", "minecord.crates.admin"),
                    List.of(),
                    List.of(new Data("mc_crate_keys", "crate keys per player"),
                            new Data("mc_deliveries", "item rewards waiting for /collect")),
                    "Needs the economy module. /crate odds shows every chance. MineCord does not sell keys; /crate give is audited.")),
            Map.entry("backpacks", new Guide("backpacks",
                    List.of(),
                    List.of("minecord.backpack", "minecord.backpack.large"),
                    List.of(),
                    List.of(new Data("mc_backpacks", "backpack contents")),
                    "Saved when the backpack closes. Switching the module off saves and closes open backpacks; contents are kept.")),
            Map.entry("worldrules", new Guide("worldrules",
                    List.of(),
                    List.of("minecord.worldrules"),
                    List.of(),
                    List.of(),
                    "Off by default. Each rule is a list of worlds in /settings; * means all. It never changes a world's own game rules, so switching it off restores everything.")),
            Map.entry("hearts", new Guide("hearts",
                    List.of(),
                    List.of("minecord.hearts", "minecord.hearts.withdraw", "minecord.hearts.revive", "minecord.hearts.admin"),
                    List.of(),
                    List.of(new Data("mc_life_pools", "hearts per player and season"), new Data("mc_life_log", "every heart won or lost"),
                            new Data("mc_heart_items", "withdrawn hearts, so each can be used once")),
                    "Cannot run together with Hardcore lives. Switching it off gives everyone normal health and game mode back; hearts are kept.")),
            Map.entry("hardcore", new Guide("hardcore",
                    List.of(),
                    List.of("minecord.lives", "minecord.lives.give", "minecord.lives.admin"),
                    List.of(),
                    List.of(new Data("mc_life_pools", "lives per player and season"), new Data("mc_life_log", "every life lost or given")),
                    "Cannot run together with Lifesteal hearts. Switching it off lets eliminated players play again; lives are kept.")),
            Map.entry("plots", new Guide("plots",
                    List.of(),
                    List.of("minecord.plots", "minecord.plots.admin", "minecord.plots.bypass"),
                    List.of(),
                    List.of(new Data("mc_plots", "plots and their owners"), new Data("mc_plot_trust", "who may build where"),
                            new Data("mc_kept_inventories", "survival items kept aside while in creative")),
                    "Needs a world, made once with /plot admin createworld. The world is never deleted. While the module is off plots are not protected.")),
            Map.entry("islands", new Guide("islands",
                    List.of("islands.challenges", "islands.values"),
                    List.of("minecord.islands", "minecord.islands.admin", "minecord.islands.bypass"),
                    List.of(),
                    List.of(new Data("mc_islands", "islands, their size and level"), new Data("mc_island_members", "who lives where"),
                            new Data("mc_island_challenges", "finished challenges")),
                    "Needs a world, made once with /island admin createworld. Upgrades and money rewards need the economy module. While it is off islands are not protected.")),
            Map.entry("mines", new Guide("mines",
                    List.of("mines.ladder"),
                    List.of("minecord.mines", "minecord.mines.admin"),
                    List.of(),
                    List.of(new Data("mc_mines", "mines and what fills them"), new Data("mc_prison_ranks", "each player's mine rank and prestige"),
                            new Data("eco_log", "RANKUP payments")),
                    "Mark a mine with /mine pos1, pos2 and create. The ladder is gameplay.mines.ladder; its ranks open mines only and never change ranks.yml or a permission.")),
            Map.entry("factions", new Guide("factions",
                    List.of(),
                    List.of("minecord.factions", "minecord.factions.admin", "minecord.factions.bypass"),
                    List.of(),
                    List.of(new Data("mc_factions", "factions"), new Data("mc_faction_members", "members and roles"), new Data("mc_faction_land", "claimed chunks"),
                            new Data("mc_faction_power", "power lost by dying"), new Data("mc_faction_relations", "allies and enemies"), new Data("eco_log", "FACTION payments")),
                    "Cannot run together with Land claims. Raids are off until you switch on factions.raids. While the module is off faction land is not protected.")),
            Map.entry("roleplay", new Guide("roleplay",
                    List.of(),
                    List.of("minecord.roleplay", "minecord.roleplay.admin"),
                    List.of(),
                    List.of(new Data("mc_characters", "characters with name, age and biography")),
                    "Replaces the chat format while roleplay.chat is on. The Discord bridge still relays all chat, also what only nearby players see: switch the bridge's chat off if that is not wanted.")),
            Map.entry("friends", new Guide("friends",
                    List.of("teleport.cooldowns.tpa", WARMUP),
                    List.of("minecord.friends"),
                    List.of(),
                    List.of(new Data("mc_friends", "friendships"), new Data("mc_friend_requests", "open friend requests"), new Data("mc_social_privacy", "who may ask, see and teleport")),
                    "Each player decides with /friend privacy who may ask them, who sees them online and who may teleport to them.")),
            Map.entry("parties", new Guide("parties",
                    List.of("teleport.cooldowns.tpa", WARMUP),
                    List.of("minecord.parties"),
                    List.of(),
                    List.of(new Data("mc_social_privacy", "who may invite")),
                    "Parties are kept in memory: they survive switching the module off, but not a server restart.")),
            Map.entry("clans", new Guide("clans",
                    List.of("teleport.cooldowns.home", WARMUP),
                    List.of("minecord.clans", "minecord.clans.admin"),
                    List.of(),
                    List.of(new Data("mc_clans", "clans, their bank and XP"), new Data("mc_clan_members", "members and roles"), new Data("mc_clan_homes", "clan homes"),
                            new Data("mc_clan_log", "what happened in each clan"), new Data("mc_social_privacy", "who may invite"), new Data("eco_log", "CLAN payments")),
                    "A disbanded clan is kept for clans.keep-days so staff can bring it back with /clan admin restore. Roles and channels on Discord are the separate clansync module.")),
            Map.entry("arenas", new Guide("arenas",
                    List.of("arenas.win-rewards"),
                    List.of("minecord.arenas", "minecord.arenas.admin"),
                    List.of(),
                    List.of(new Data("mc_arenas", "arenas and their floors"), new Data("mc_match_kept", "items kept aside during a match"), new Data("mc_matches", "match results"),
                            new Data("mc_match_players", "who played and their place"), new Data("mc_game_stats", "wins and best times"), new Data("mc_play_rewards", "every reward paid")),
                    "/arena build <name> <game> makes a ready arena where you stand; /arena create and /arena set use your own build. Switching the module off ends matches and gives everyone their items back.")),
            Map.entry("gameevents", new Guide("gameevents",
                    List.of(),
                    List.of("minecord.gameevents", "minecord.gameevents.admin"),
                    List.of(),
                    List.of(new Data("mc_game_events", "events, their settings and results"), new Data("mc_game_event_entries", "who takes part and their score"), new Data("mc_play_rewards", "every reward paid")),
                    "Tournaments also need the arenas module and an open arena. Goals and seasons go on after a restart; a hunt, boss or tournament that is cut off is called off without rewards. Showing events on Discord is the separate eventcast module.")),
            Map.entry("bundles", new Guide("bundles",
                    List.of(),
                    List.of("minecord.bundles.admin"),
                    List.of(),
                    List.of(new Data("mc_play_rewards", "every reward paid")),
                    "Bundles are kept in custom/bundles.yml. Rules, custom commands and menus give one with the step \"bundle <name>\"; /bundle give does it by hand.")),
            Map.entry("menus", new Guide("menus",
                    List.of(),
                    List.of("minecord.menus", "minecord.menus.admin", "minecord.automation.commands"),
                    List.of(),
                    List.of(new Data("mc_auto_players", "who used an item with a cooldown or a once-only limit")),
                    "Menus are kept in custom/menus.yml. /menu template makes a ready one and /menu edit changes it by clicking.")),
            Map.entry("automation", new Guide("automation",
                    List.of(),
                    List.of("minecord.automation.admin", "minecord.automation.commands", "minecord.automation.notify"),
                    List.of(),
                    List.of(new Data("mc_auto_rules", "pauses and next times"), new Data("mc_auto_players", "who already had a once-only rule"), new Data("mc_auto_runs", "the history"),
                            new Data("mc_auto_values", "last known ranks and whether the server stopped properly")),
                    "Rules are kept in custom/automations.yml. /automation template makes a ready one. Console commands stay off until automation.console is on. Posting on Discord is the separate autocast module.")),
            Map.entry("customcommands", new Guide("customcommands",
                    List.of(),
                    List.of("minecord.customcommands.admin", "minecord.automation.commands"),
                    List.of(),
                    List.of(new Data("mc_auto_players", "who used a command with a cooldown or a once-only limit"), new Data("mc_auto_runs", "the history")),
                    "Commands are kept in custom/commands.yml. A name that another plugin already uses is never taken over.")),
            Map.entry("health", new Guide("health",
                    List.of(),
                    List.of("minecord.health", "minecord.ops.alerts"),
                    List.of(),
                    List.of(new Data("mc_health", "points of the trend"), new Data("mc_health_days", "totals per day, only numbers"), new Data("mc_signals", "alerts"),
                            new Data("mc_ops_values", "when the server was last seen running")),
                    "The bot runs inside the server, so a crash is told at the next start and a hang while it lasts. For an alert while the server is off, use a watcher outside it. Alerts on Discord are the separate opscast module.")),
            Map.entry("backups", new Guide("backups",
                    List.of("backups.folder"),
                    List.of("minecord.backups", "minecord.backups.restore", "minecord.ops.alerts"),
                    List.of(),
                    List.of(),
                    "A backup is one zip with Minecord's files and database, and the worlds when you ask for them. It never has the bot token in it. /backup restore works at the next start and moves what was there aside. Worlds are only unpacked beside the server; you put them in place yourself.")),
            Map.entry("security", new Guide("security",
                    List.of(),
                    List.of("minecord.security", "minecord.ops.alerts"),
                    List.of(),
                    List.of(new Data("mc_staff_access", "who has staff access and who looked at it"), new Data("mc_action_reviews", "staff actions that were ticked off"), new Data("mc_signals", "warnings"),
                            new Data("mc_address_marks", "scrambled addresses, only with security.shared-address")),
                    "It only shows and asks. Nobody is punished or loses access because of a warning.")),
            Map.entry("joinguard", new Guide("joinguard",
                    List.of(),
                    List.of("minecord.joinguard", "minecord.chatfilter.bypass", "minecord.ops.alerts"),
                    List.of(),
                    List.of(new Data("mc_signals", "floods and message waves")),
                    "Who was here before can always join. A closed door opens by itself, and at a restart. Behind a proxy, leave joinguard.per-address at 0 unless it forwards addresses.")),
            Map.entry("privacy", new Guide("privacy",
                    List.of(),
                    List.of("minecord.mydata", "minecord.privacy.admin", "minecord.ops.alerts"),
                    List.of(),
                    List.of(new Data("mc_data_requests", "who asked for a copy or a deletion")),
                    "An approved deletion happens when the server starts the next time. Punishments, reports and audit trails stay. Minecraft's own files (inventory, position) and older backups are not changed.")),
            Map.entry("vault", new Guide("vault",
                    List.of(),
                    List.of("minecord.admin"),
                    List.of(),
                    List.of(),
                    "Needs the Vault plugin. Balances stay in Minecord; other plugins ask for them. Vault's shared banks are not offered. /integrations shows whose money other plugins use.")),
            Map.entry("placeholders", new Guide("placeholders",
                    List.of(),
                    List.of("minecord.admin"),
                    List.of(),
                    List.of(),
                    "Needs PlaceholderAPI. Names such as %minecord_balance%, %minecord_rank%, %minecord_clan% and %minecord_playtime% are listed in docs/INTEGRATIONS.md. Text that players write is never filled in.")),
            Map.entry("luckperms", new Guide("luckperms",
                    List.of(),
                    List.of("minecord.admin"),
                    List.of(),
                    List.of(),
                    "Needs LuckPerms. Minecord reads groups and prefixes and never changes them. A group counts as a rank when ranks.yml has a rank with the same name.")),
            Map.entry("bedrock", new Guide("bedrock",
                    List.of(),
                    List.of("minecord.admin"),
                    List.of(),
                    List.of(),
                    "Needs Floodgate, or Geyser when Floodgate is not there. Menus work for Bedrock players as they are.")),
            Map.entry("worldedit", new Guide("worldedit",
                    List.of(),
                    List.of("minecord.arenas.admin", "minecord.mines.admin"),
                    List.of(),
                    List.of(),
                    "Needs WorldEdit or FastAsyncWorldEdit. Select with the wand, then /arena edit <name> selection or /mine selection.")),
            Map.entry("regions", new Guide("regions",
                    List.of(),
                    List.of("minecord.admin"),
                    List.of(),
                    List.of(),
                    "Needs WorldGuard. Someone who is a member of every region in a chunk may still claim it. WorldGuard keeps protecting its regions by itself.")),
            Map.entry("api", new Guide("api",
                    List.of(),
                    List.of("minecord.admin"),
                    List.of(),
                    List.of(),
                    "For people who write plugins: docs/API.md.")),
            Map.entry("language", new Guide("language",
                    List.of(),
                    List.of("minecord.messages"),
                    List.of(),
                    List.of(),
                    "Copy a line from plugins/Minecord/lang/en.yml, change it and use /messages reload. Texts on Discord stay English.")),
            Map.entry("datamove", new Guide("datamove",
                    List.of(),
                    List.of("minecord.datamove"),
                    List.of(),
                    List.of(),
                    "Shows what would happen first and changes nothing without confirm. A copy of the database from before goes to plugins/Minecord/datamove.")));

    private ModuleGuide() { }

    /** The guide for a Minecraft module id (any case), or null when the module has none. */
    public static Guide find(String moduleId) {
        return moduleId == null ? null : GUIDES.get(moduleId.toLowerCase(Locale.ROOT));
    }

    /** Ids of every module that has a guide. */
    public static java.util.Set<String> ids() {
        return GUIDES.keySet();
    }

    /**
     * The tuning rows as {@code gameplay.<key> = <value>}. {@code lookup} gets the key under {@code gameplay.} and
     * returns the value as text, or null when config.yml has no such key (the code then uses its built-in default).
     */
    public static List<String> configRows(Guide guide, Function<String, String> lookup) {
        List<String> rows = new ArrayList<>();
        for (String key : guide.configKeys()) {
            String value = lookup.apply(key);
            rows.add("gameplay." + key + " = " + (value == null ? "(not in config.yml, built-in default)" : value));
        }
        return rows;
    }

    /** The whole page as plain text lines (for the console and {@code /setup module <id>}); no colour codes. */
    public static List<String> text(String displayName, boolean now, Guide guide, Function<String, String> lookup) {
        List<String> out = new ArrayList<>();
        out.add(displayName + " (" + guide.moduleId() + "): " + (now ? "on" : "off"));
        out.add("Commands: " + (guide.commands().isEmpty() ? "none" : String.join(" ", guide.commands())));
        List<String> rows = configRows(guide, lookup);
        out.add(rows.isEmpty() ? "Tuning in config.yml: none" : "Tuning in config.yml (edit it, then /minecord reload):");
        for (String row : rows) out.add("  " + row);
        List<String> perms = new ArrayList<>(guide.permissions());
        perms.addAll(guide.patterns());
        out.add(perms.isEmpty() ? "Permissions that change it: none" : "Permissions that change it:");
        for (String perm : perms) out.add("  " + perm);
        if (guide.data().isEmpty()) {
            out.add("Stored data: none");
        } else {
            out.add("Kept when switched off (never deleted):");
            for (Data d : guide.data()) out.add("  " + d.what() + " (table " + d.table() + ")");
        }
        if (guide.note() != null) out.add(guide.note());
        return out;
    }

    private static List<String> concat(List<String> a, List<String> b) {
        List<String> out = new ArrayList<>(a);
        out.addAll(b);
        return List.copyOf(out);
    }
}
