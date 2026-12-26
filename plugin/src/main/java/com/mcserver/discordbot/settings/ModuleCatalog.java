package com.mcserver.discordbot.settings;

import com.mcserver.discordbot.bridge.BridgeEvent;

/**
 * The modules this build knows about. The gameplay switches keep reading the old {@code gameplay.<x>.enabled}
 * config.yml paths as a fallback, so servers that already turned something off stay off after upgrading.
 */
public final class ModuleCatalog {

    private ModuleCatalog() { }

    public static ModuleRegistry defaults() {
        ModuleRegistry r = new ModuleRegistry();
        gameplay(r, "homes", "Homes", "Set and teleport to personal homes.");
        gameplay(r, "warps", "Warps", "Server warps players can teleport to.");
        gameplay(r, "spawn", "Spawn", "The /spawn point.");
        gameplay(r, "tpa", "Teleport requests", "Ask another player to teleport to you or you to them.");
        gameplay(r, "rtp", "Random teleport", "Teleport to a random safe place.");
        gameplay(r, "economy", "Economy", "Balances, paying players and the money ledger.");
        gameplay(r, "trade", "Trading", "Safe player-to-player item and money trades.");
        gameplay(r, "kits", "Kits", "Claimable item kits with cooldowns.");
        gameplay(r, "stats", "Statistics", "Player profiles, playtime and counters.");
        gameplay(r, "moderation", "Moderation", "Staff mutes, warnings and freezes for Minecraft players.");
        gameplay(r, "activity", "Activity log", "Staff log of joins, quits, deaths and optionally commands, read with /activity.");
        gameplay(r, "announcements", "Announcements", "Rotating chat messages on a timer, set in config.yml and managed with /announcements.");
        gameplay(r, "protection", "Spawn protection", "Stops players without the bypass permission from building near a world spawn.");
        r.suggests("trade", "economy");
        r.suggests("kits", "economy");
        r.suggests("rtp", "economy");

        // BETA-02: everyday player and admin tools
        gameplay(r, "adminutils", "Admin utilities", "Fly, gamemode, heal, feed, god, speed, repair, hat, workbench, invsee and staff teleports.");
        for (String command : com.mcserver.discordbot.game.admin.AdminRules.COMMANDS) {
            r.define(SettingDefinition.bool("adminutils." + command, "adminutils", true, null, "Allows /" + command + " (still needs its permission)."));
        }
        r.define(SettingDefinition.integer("adminutils.near-radius", "adminutils", 100, 1, 1000, null, "Blocks /near looks around."));
        gameplay(r, "social", "Social", "Private messages, reply, ignore, nicknames and social spy.");
        r.define(SettingDefinition.bool("social.msg", "social", true, null, "Private messages: /msg, /reply and /msgtoggle."));
        r.define(SettingDefinition.bool("social.ignore", "social", true, null, "/ignore hides a player's messages and chat."));
        r.define(SettingDefinition.bool("social.nick", "social", true, null, "/nick sets a display name."));
        r.define(SettingDefinition.bool("social.socialspy", "social", true, null, "/socialspy lets staff read private messages."));
        r.define(SettingDefinition.integer("social.nick-max-length", "social", 16, 3, 32, null, "Longest nickname, without colour codes."));
        gameplay(r, "mail", "Mail", "Offline mail with an inbox and unread notices on join.");
        r.define(SettingDefinition.integer("mail.expiry-days", "mail", 30, 1, 365, null, "Mail older than this is removed when the module starts."));
        r.define(SettingDefinition.integer("mail.max-inbox", "mail", 50, 1, 500, null, "Most messages one mailbox holds."));
        gameplay(r, "chat", "Chat format", "Chat format with ranks, colours and an optional local channel.", false);
        r.define(SettingDefinition.string("chat.format", "chat", com.mcserver.discordbot.game.chat.ChatFormat.DEFAULT, 200, null,
                "Chat line: {rank}, {team}, {name}, {world}, {message}; & colours."));
        r.define(SettingDefinition.integer("chat.local-radius", "chat", 0, 0, 10000, null, "Blocks local chat reaches (0 = no local channel)."));
        r.define(SettingDefinition.bool("chat.colours", "chat", true, null, "Players with cubora.chat.colour may use & colours."));
        gameplay(r, "chatfilter", "Chat filter", "Blocked words, capitals, links and spam in Minecraft chat.", false);
        r.define(SettingDefinition.bool("chatfilter.words", "chatfilter", true, null, "Stars out gameplay.chatfilter.blocked-words."));
        r.define(SettingDefinition.bool("chatfilter.caps", "chatfilter", true, null, "Lowers messages that are mostly capitals."));
        r.define(SettingDefinition.integer("chatfilter.caps-percent", "chatfilter", 70, 10, 100, null, "Percent of capitals that counts as shouting."));
        r.define(SettingDefinition.bool("chatfilter.links", "chatfilter", true, null, "Blocks messages with links."));
        r.define(SettingDefinition.bool("chatfilter.spam", "chatfilter", true, null, "Blocks repeated and very fast messages."));
        r.define(SettingDefinition.integer("chatfilter.repeat-seconds", "chatfilter", 10, 0, 600, null, "Seconds in which the same message counts as a repeat."));
        gameplay(r, "visuals", "Visuals", "Server list MOTD and tab list header and footer.", false);
        r.define(SettingDefinition.string("visuals.motd", "visuals", "", 200, null, "Server list MOTD; & colours, | new line. Empty = server.properties."));
        r.define(SettingDefinition.string("visuals.tab-header", "visuals", "", 200, null, "Tab list header; {online}, {max}, {player}."));
        r.define(SettingDefinition.string("visuals.tab-footer", "visuals", "", 200, null, "Tab list footer; {online}, {max}, {player}."));

        // BETA-03: administration, moderation and protection
        gameplay(r, "staff", "Staff tools", "Vanish, staff chat, maintenance, restart warnings and whitelist requests.");
        r.define(SettingDefinition.bool("staff.vanish", "staff", true, null, "/vanish hides staff from players."));
        r.define(SettingDefinition.bool("staff.staffchat", "staff", true, null, "/staffchat sends messages only staff see."));
        r.define(SettingDefinition.bool("staff.whitelist-requests", "staff", true, null, "Records players refused by the whitelist for /wlrequests."));
        r.define(SettingDefinition.bool("staff.maintenance-mode", "staff", false, null, "Maintenance: only cubora.staff.maintenance.bypass may join."));
        r.define(SettingDefinition.bool("staff.restart-shutdown", "staff", true, null, "/restartwarn stops the server at zero (off = warn only)."));
        gameplay(r, "reports", "Player reports", "/report for players; /reports to claim, view and close them for staff.");
        r.define(SettingDefinition.integer("reports.cooldown-seconds", "reports", 60, 0, 3600, null, "Seconds a player waits between reports."));
        r.suggests("reports", "moderation");
        gameplay(r, "appeals", "Appeals", "Players appeal a punishment with /appeal; staff decide with /appeals.");
        r.requires("appeals", "moderation");
        gameplay(r, "claims", "Land claims", "Chunk claims with trust and flags that protect builds and containers.", false);
        r.define(SettingDefinition.integer("claims.max-chunks", "claims", 16, -1, 100000, null, "Most chunks one player may claim (-1 = no limit)."));
        r.define(SettingDefinition.string("claims.blocked-worlds", "claims", "", 200, null, "Worlds where land cannot be claimed, comma separated."));
        gameplay(r, "blocklog", "Block history", "Who broke, placed or opened what, with lookups and previewed rollbacks.", false);
        r.define(SettingDefinition.integer("blocklog.retention-days", "blocklog", 30, 1, 3650, null, "Days block history is kept."));
        r.define(SettingDefinition.bool("blocklog.containers", "blocklog", true, null, "Also records who opened containers."));
        // economy and progression. Off by default: each one adds or removes money, so the owner opts in.
        gameplay(r, "rewards", "Daily rewards", "A daily money reward that grows with a streak: /daily and /daily top.", false);
        r.define(SettingDefinition.integer("rewards.daily-amount", "rewards", 50, 0, 1_000_000_000L, null, "Money paid by /daily on the first day of a streak."));
        r.define(SettingDefinition.integer("rewards.streak-bonus", "rewards", 10, 0, 1_000_000_000L, null, "Extra money for each further day in a row."));
        r.define(SettingDefinition.integer("rewards.streak-cap-days", "rewards", 7, 0, 365, null, "Streak days that still raise the reward (0 = no bonus)."));
        r.define(SettingDefinition.bool("rewards.join-reminder", "rewards", true, null, "Tells players on join when their daily reward is ready."));
        r.define(SettingDefinition.integer("rewards.season-xp", "rewards", 20, 0, 1_000_000, null, "Season XP for each daily claim (needs the seasons module)."));
        r.requires("rewards", "economy");
        gameplay(r, "banknotes", "Banknotes", "Turn money into paper notes with /withdraw; right-click a note to cash it.", false);
        r.define(SettingDefinition.integer("banknotes.min-amount", "banknotes", 1, 1, 1_000_000_000_000L, null, "Smallest banknote."));
        r.define(SettingDefinition.integer("banknotes.max-amount", "banknotes", 1_000_000, 1, 1_000_000_000_000L, null, "Largest banknote."));
        r.requires("banknotes", "economy");
        gameplay(r, "shop", "Server shop", "Buy and sell items with /shop and /sell; prices are in gameplay.shop.items.", false);
        r.define(SettingDefinition.bool("shop.buy", "shop", true, null, "Players may buy from the shop."));
        r.define(SettingDefinition.bool("shop.sell", "shop", true, null, "Players may sell to the shop."));
        r.define(SettingDefinition.integer("shop.sell-tax-percent", "shop", 0, 0, 100, null, "Percent of every sale the server keeps."));
        r.requires("shop", "economy");
        gameplay(r, "bounties", "Bounties", "Put money on a player's head; whoever kills them collects it.", false);
        r.define(SettingDefinition.integer("bounties.min-amount", "bounties", 10, 1, 1_000_000_000_000L, null, "Smallest bounty."));
        r.define(SettingDefinition.bool("bounties.announce", "bounties", true, null, "Announces new and claimed bounties in chat."));
        r.requires("bounties", "economy");
        gameplay(r, "bank", "Bank", "A bank account beside the wallet with daily interest: /bank.", false);
        r.define(SettingDefinition.bool("bank.interest", "bank", true, null, "Money in the bank earns interest."));
        r.define(SettingDefinition.integer("bank.interest-basis-points", "bank", 10, 0, 1000, null, "Daily interest in 1/100 of a percent (10 = 0.1% a day)."));
        r.define(SettingDefinition.integer("bank.interest-cap", "bank", 100_000, 0, 1_000_000_000_000L, null, "Interest is paid on at most this much of a balance."));
        r.define(SettingDefinition.integer("bank.max-balance", "bank", 1_000_000_000_000L, 1, 1_000_000_000_000L, null, "Most money one bank account holds."));
        r.requires("bank", "economy");
        gameplay(r, "auction", "Auction house", "Players list items for a fixed price or for bids: /ah. Sold items wait in /collect.", false);
        r.define(SettingDefinition.integer("auction.min-price", "auction", 1, 1, 1_000_000_000L, null, "Lowest price or starting bid."));
        r.define(SettingDefinition.integer("auction.default-hours", "auction", 48, 1, 720, null, "How long a listing runs when no time is given."));
        r.define(SettingDefinition.integer("auction.max-hours", "auction", 168, 1, 720, null, "Longest a listing may run."));
        r.define(SettingDefinition.integer("auction.max-listings", "auction", 5, 1, 100, null, "Open listings one player may have."));
        r.define(SettingDefinition.integer("auction.listing-fee-percent", "auction", 0, 0, 100, null, "Percent of the price charged to list (kept by the server)."));
        r.define(SettingDefinition.integer("auction.sale-tax-percent", "auction", 5, 0, 100, null, "Percent of each sale the server keeps."));
        r.define(SettingDefinition.integer("auction.bid-step-percent", "auction", 5, 0, 100, null, "How much a new bid must beat the last one by."));
        r.requires("auction", "economy");
        gameplay(r, "jobs", "Jobs", "Earn money and levels by mining, chopping, farming, hunting and fishing: /jobs.", false);
        r.define(SettingDefinition.integer("jobs.max-jobs", "jobs", 2, 1, 20, null, "Jobs one player may have at once."));
        r.define(SettingDefinition.integer("jobs.level-bonus-percent", "jobs", 2, 0, 100, null, "Extra pay per job level above 1."));
        r.define(SettingDefinition.integer("jobs.max-level", "jobs", 50, 1, 1000, null, "Highest level that still raises pay."));
        r.define(SettingDefinition.bool("jobs.ignore-placed", "jobs", true, null, "Breaking blocks players placed pays nothing."));
        r.define(SettingDefinition.bool("jobs.pay-spawner-mobs", "jobs", false, null, "Mobs from spawners pay."));
        r.define(SettingDefinition.integer("jobs.hourly-cap", "jobs", 0, 0, 1_000_000_000L, null, "Most job money per player per hour (0 = no cap)."));
        r.define(SettingDefinition.integer("jobs.season-xp-percent", "jobs", 10, 0, 1000, null, "Season XP given as a percent of job xp."));
        r.requires("jobs", "economy");
        gameplay(r, "quests", "Daily quests", "A few new quests every day with money and season XP: /quests.", false);
        r.define(SettingDefinition.integer("quests.per-day", "quests", 3, 1, 10, null, "Quests each player gets per day."));
        r.requires("quests", "economy");
        gameplay(r, "achievements", "Achievements", "One-time goals with money rewards: /achievements.", false);
        r.define(SettingDefinition.integer("achievements.reward-percent", "achievements", 100, 0, 1000, null, "Achievement money as a percent of the built-in amounts."));
        r.requires("achievements", "economy");
        gameplay(r, "seasons", "Seasons", "A seasonal reward track filled by quests, jobs and daily rewards: /season.", false);
        r.define(SettingDefinition.string("seasons.season", "seasons", "1", 32, null, "Season name; a new name starts a new season (old progress is kept)."));
        r.requires("seasons", "economy");
        gameplay(r, "crates", "Crates", "Open crates with keys; every reward's odds are shown: /crate.", false);
        r.requires("crates", "economy");
        gameplay(r, "backpacks", "Double ender chest", "An ender chest with twice the room: /enderchest.", false);
        r.define(SettingDefinition.bool("backpacks.ender-chest-block", "backpacks", true, null, "Clicking an ender chest block opens the double one too."));
        gameplay(r, "workstations", "Workstation commands", "Craft, smith and repair anywhere: /craft, /anvil, /smithing and more.", false);
        gameplay(r, "panel", "On-screen panel", "A small panel at the side of the screen with a title and lines of your choice: /panel.", false);
        for (String[] line : new String[][] {{"name", "The player's name."}, {"rank", "Their rank or group."}, {"money", "Their money, in worlds where money is used."},
                {"world", "Which world they are in, when there are several."}, {"online", "How many are playing."}, {"ping", "Their connection speed (ping)."}}) {
            r.define(SettingDefinition.bool("panel." + line[0], "panel", true, null, line[1]));
        }
        for (String[] line : new String[][] {{"playtime", "How long they have played."}, {"kills", "How many players they killed."}, {"deaths", "How often they died."}}) {
            r.define(SettingDefinition.bool("panel." + line[0], "panel", false, null, line[1] + " Needs the statistics feature."));
        }
        r.define(SettingDefinition.bool("panel.lobby", "panel", true, null, "Also show it in the lobby. Single worlds have their own switch."));
        r.define(SettingDefinition.string("panel.title", "panel", "Cubora", 60, null, "The title on top, such as the name of your server. & colours work."));
        r.define(SettingDefinition.string("panel.colour", "panel", "gold", 20, null, "Its colour: gold, aqua, green, red, light_purple, blue, yellow, white or a number such as #ff8800."));
        r.define(SettingDefinition.string("panel.text", "panel", "", 200, null, "Lines of your own at the bottom, with | between them. & colours, {player}, {rank}, {money}, {world}, {online}, {ping}, {kills}, {deaths} and {playtime} work."));
        gameplay(r, "combatlog", "Combat log protection", "Leaving in the middle of a fight counts as dying, and nobody can teleport out of one.", false);
        r.define(SettingDefinition.integer("combatlog.seconds", "combatlog", 15, 3, 300, null, "Seconds a fight lasts after the last hit."));
        for (String feeder : java.util.List.of("rewards", "jobs", "quests")) r.suggests(feeder, "achievements", "seasons");
        // mode mechanics and per-world rules. Off by default; see ModeModules.
        ModeModules.register(r);
        // friends, parties and clans. Off by default; see SocialModules.
        SocialModules.register(r);
        // arenas, minigames and server events. Off by default; see PlayModules.
        PlayModules.register(r);
        // automations, custom commands, menus and bundles. Off by default; see CustomModules.
        CustomModules.register(r);
        // health, backups, security, join protection and personal data. Off by default; see OpsModules.
        OpsModules.register(r);
        // other plugins, the developer API, languages and moving data; see ConnectModules.
        ConnectModules.register(r);
        // Permission groups and chest shops. Off by default; see ExtraModules.
        ExtraModules.register(r);
        r.register(new ModuleDefinition("leveling", "Leveling", "Chat XP, levels, /rank and /leaderboard on Discord.",
                ModuleSide.DISCORD, true, "features.leveling"));
        r.define(SettingDefinition.integer("leveling.xp-per-message", "leveling", 15, 1, 1000, "leveling.xp-per-message",
                "XP given for a chat message."));
        r.define(SettingDefinition.integer("leveling.cooldown-seconds", "leveling", 60, 0, 86400, "leveling.cooldown-seconds",
                "Seconds a member must wait between messages that give XP."));
        r.register(new ModuleDefinition("automod", "AutoMod", "Discord chat rules: spam, invites, caps, banned words and /automod.",
                ModuleSide.DISCORD, true, null));
        r.register(new ModuleDefinition(BridgeEvent.MODULE, "Chat bridge",
                "Minecraft chat and events in a Discord channel, and Discord messages in game. See /bridge.",
                ModuleSide.DISCORD, true, null));
        for (BridgeEvent e : BridgeEvent.values()) {
            r.define(SettingDefinition.bool(e.key(), BridgeEvent.MODULE, true, e.legacyPath(), e.description()));
        }
        r.define(SettingDefinition.bool("bridge.server-silent", BridgeEvent.MODULE, false, null, "Server online and offline messages make no sound."));
        r.define(SettingDefinition.bool("bridge.join-quit-silent", BridgeEvent.MODULE, false, null, "Join and leave messages make no sound."));
        r.define(SettingDefinition.bool("bridge.world-tag", BridgeEvent.MODULE, true, null, "Say under a chat line which world it came from."));
        r.define(SettingDefinition.string(com.mcserver.discordbot.bridge.ConsoleChannel.SETTING, BridgeEvent.MODULE, "off", 8, null,
                com.mcserver.discordbot.bridge.ConsoleChannel.ABOUT));
        // Discord community modules. On by default: each does nothing in a server until staff set it up there,
        // and each can also be switched off per server with /modules.
        for (com.mcserver.discordbot.guild.CommunityModules.Def d : com.mcserver.discordbot.guild.CommunityModules.ALL) {
            r.register(new ModuleDefinition(d.id(), d.name(), d.description(), ModuleSide.DISCORD, true, null));
        }
        r.suggests("profiles", "leveling");
        r.suggests("applications", "tickets");
        r.define(SettingDefinition.bool("statusboard.presence", "statusboard", true, null, "The bot shows what it is \"playing\" under its name."));
        r.define(SettingDefinition.string("statusboard.activity", "statusboard", "Minecraft with Cubora ({players} online)", 100, null,
                "What the bot is \"playing\" on Discord. {players} and {max} are filled in."));
        r.suggests("cases", "logs");
        // one identity on both sides. See CrossModules for the switches of each.
        com.mcserver.discordbot.cross.CrossModules.register(r);
        return r;
    }

    private static void gameplay(ModuleRegistry r, String id, String name, String description) {
        gameplay(r, id, name, description, true);
    }

    private static void gameplay(ModuleRegistry r, String id, String name, String description, boolean on) {
        r.register(new ModuleDefinition(id, name, description, ModuleSide.MINECRAFT, on, "gameplay." + id + ".enabled"));
    }
}
