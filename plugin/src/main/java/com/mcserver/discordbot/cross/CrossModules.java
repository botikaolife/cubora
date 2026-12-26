package com.mcserver.discordbot.cross;

import com.mcserver.discordbot.guild.CommunityModules;
import com.mcserver.discordbot.settings.ModuleDefinition;
import com.mcserver.discordbot.settings.ModuleRegistry;
import com.mcserver.discordbot.settings.ModuleSide;
import com.mcserver.discordbot.settings.SettingDefinition;
import net.dv8tion.jda.api.Permission;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * The cross-platform modules: accounts, clans on Discord, game events, automations and operations: they join a Discord account and a Minecraft player. All are on the Discord
 * side, because they need the bot. They are on by default but each does nothing until staff or the player set it up;
 * anything that moves money or mirrors punishments has its own switch that ships off. Pure data.
 */
public final class CrossModules {

    public static final String ACCOUNTS = "accounts";
    public static final String CARDS = "playercards";
    public static final String RANKSYNC = "ranksync";
    public static final String MODSYNC = "modsync";
    public static final String APPEALS = "mcappeals";
    public static final String EVENTSYNC = "eventsync";
    public static final String NOTIFY = "notifications";
    public static final String FEEDS = "mcfeeds";
    public static final String MONEY = "discordmoney";
    public static final String REMOTE = "remote";
    public static final String CLANSYNC = "clansync";
    public static final String EVENTCAST = "eventcast";
    public static final String AUTOCAST = "autocast";
    public static final String OPSCAST = "opscast";
    public static final String MYDATA = "mydata";
    public static final String SETTINGS = "discordsettings";
    public static final String SETTINGVOTES = "settingvotes";

    /** The modules with Discord commands; servers may switch each one off with {@code /modules}. */
    public static final List<CommunityModules.Def> ALL = List.of(
            def(ACCOUNTS, "Accounts", "Linking a Discord and a Minecraft account, link history and privacy.", "link"),
            def(CARDS, "Player cards", "One shared profile per linked player; staff lookup and unlink.", "player"),
            def(RANKSYNC, "Rank sync", "Keeps ranks, teams and roles in step and gives permissions to roles.", "ranksync",
                    Permission.MANAGE_ROLES),
            def(MODSYNC, "Moderation sync", "One case history per person; can mirror bans and mutes both ways.", "modsync",
                    Permission.BAN_MEMBERS, Permission.MODERATE_MEMBERS, Permission.VIEW_AUDIT_LOGS),
            def(APPEALS, "Appeals on Discord", "Players appeal Minecraft punishments from Discord, even while banned.", "mcappeal"),
            def(NOTIFY, "Notifications", "Private messages about Minecraft events, chosen by each player.", "notify"),
            def(FEEDS, "Minecraft feeds", "Posts Minecraft reports, punishments, auctions and more in chosen channels.", "mcfeeds"),
            def(MONEY, "Money on Discord", "Balance, history and confirmed payments for linked players.", "money"),
            def(REMOTE, "Remote controls", "Maintenance, announcements, whitelist and player actions with audit.", "remote"),
            def(CLANSYNC, "Teams on Discord", "A role and private channel per Minecraft team, with team chat both ways.", "team",
                    Permission.MANAGE_ROLES, Permission.MANAGE_CHANNEL, Permission.MESSAGE_HISTORY),
            def(EVENTCAST, "Game events on Discord", "Posts Minecraft events with sign-up buttons and their results.", "gameevent"),
            def(AUTOCAST, "Automation on Discord", "Posts and alerts from automations, controls for staff, and custom answers.", "automation"),
            def(OPSCAST, "Server operations on Discord", "Health, backups and warnings for staff: alerts in a staff channel and /ops.", "ops"),
            def(MYDATA, "Personal data on Discord", "Members see, copy or ask to delete what is stored about them.", "mydata"),
            def(SETTINGS, "Settings on Discord", "Admins switch features of the Minecraft server and its worlds on Discord.", "settings"),
            def(SETTINGVOTES, "Votes on server settings", "Members vote on settings such as keep inventory; the result is carried out.", "settingvote"));

    private CrossModules() { }

    private static CommunityModules.Def def(String id, String name, String description, String command, Permission... extra) {
        Set<Permission> perms = EnumSet.of(Permission.VIEW_CHANNEL, Permission.MESSAGE_SEND, Permission.MESSAGE_EMBED_LINKS);
        perms.addAll(List.of(extra));
        return new CommunityModules.Def(id, name, description, List.of(command), perms);
    }

    /** Every module a server can switch, for {@code /modules}. */
    public static List<CommunityModules.Def> withCommunity() {
        List<CommunityModules.Def> out = new ArrayList<>(CommunityModules.ALL);
        out.addAll(ALL);
        return out;
    }

    public static void register(ModuleRegistry r) {
        for (CommunityModules.Def d : ALL) {
            r.register(new ModuleDefinition(d.id(), d.name(), d.description(), ModuleSide.DISCORD, true, null));
        }
        r.register(new ModuleDefinition(EVENTSYNC, "Events in Minecraft",
                "Discord events in game: /events lists them, takes answers and reminds players.", ModuleSide.DISCORD, true, null));

        integer(r, "accounts.code-minutes", ACCOUNTS, 5, 1, 30, "Minutes a link code works.");
        integer(r, "accounts.relink-cooldown-hours", ACCOUNTS, 24, 0, 720, "Hours before a linked account can move to another one (0 = no wait).");

        r.define(SettingDefinition.string("ranksync.permission-allow", RANKSYNC,
                "cubora.homes.,cubora.rtp.free,cubora.chat.colour,cubora.backpack.large", 200, null,
                "Permissions a role may give, comma separated; a trailing dot allows a group."));
        bool(r, NameTags.SWITCH_TAGS, RANKSYNC, true, "Show linked players' Discord rank and colour on their name, in the TAB list and chat.");
        bool(r, NameTags.SWITCH_VOICE, RANKSYNC, true, "Mark who is in a Discord voice call in the TAB list; /incall lists them.");
        bool(r, OpAdmin.SWITCH, RANKSYNC, true, "Linked OPs get an Administrator role on Discord. Needs online-mode.");
        bool(r, "ranksync.permissions", RANKSYNC, true, "Roles may give Minecraft permissions from the allow list.");

        bool(r, "discordmoney.pay", MONEY, false, "Players may pay others from Discord.");
        bool(r, "discordmoney.pay-offline", MONEY, false, "Paying from Discord also works while the payer is offline in Minecraft.");
        integer(r, "discordmoney.daily-limit", MONEY, 1000, 0, 1_000_000_000L, "Most money one player can pay from Discord in 24 hours (0 = no limit).");
        bool(r, "discordmoney.top", MONEY, true, "/money top shows the richest players.");
        bool(r, "discordmoney.staff", MONEY, false, "Admins may give and take money from Discord.");

        bool(r, "remote.require-link", REMOTE, true, "Staff must have a linked Minecraft account to use /remote.");
        bool(r, "remote.maintenance", REMOTE, true, "/remote maintenance.");
        bool(r, "remote.announce", REMOTE, true, "/remote announce.");
        bool(r, "remote.whitelist", REMOTE, true, "/remote whitelist: decide whitelist requests.");
        bool(r, "remote.players", REMOTE, true, "/remote player: kick, mute, warn, freeze and message.");

        bool(r, "notifications.default-on", NOTIFY, false, "Linked players get notifications without choosing them first.");
        for (NotifyKind k : NotifyKind.values()) bool(r, k.settingKey(), NOTIFY, true, "Allows notifications about: " + k.label() + ".");

        integer(r, "eventsync.reminder-minutes", EVENTSYNC, 15, 0, 1440, "Minutes before an event to remind players in game (0 = off).");
        bool(r, "eventsync.answers", EVENTSYNC, true, "Players may answer an event with /events going, maybe or no.");

        integer(r, "clansync.max-clans", CLANSYNC, 40, 1, 200, "Most teams that get a role in one server (a category holds 50 channels).");

        integer(r, "settingvotes.min-votes", SETTINGVOTES, 1, 1, 1000, "Votes it takes at least before a yes counts.");
        bool(r, "settingvotes.linked-only", SETTINGVOTES, false, "Only members with a linked Minecraft account may vote.");

        bool(r, "autocast.answers", AUTOCAST, true, "Custom commands with a Discord answer work there, like !website.");

        r.suggests(AUTOCAST, "automation", "customcommands");
        r.suggests(OPSCAST, "health", "backups", "security", "joinguard");
        r.suggests(MYDATA, "privacy");
        r.suggests(CLANSYNC, "clans", ACCOUNTS);
        r.suggests(EVENTCAST, "gameevents", ACCOUNTS);
        r.suggests(CARDS, "stats", "economy", ACCOUNTS);
        r.suggests(RANKSYNC, ACCOUNTS);
        r.suggests(MODSYNC, "moderation", ACCOUNTS);
        r.suggests(APPEALS, "appeals", ACCOUNTS);
        r.suggests(EVENTSYNC, "events", ACCOUNTS);
        r.suggests(MONEY, "economy", ACCOUNTS);
        r.suggests(REMOTE, "staff", "moderation");
        r.suggests(NOTIFY, ACCOUNTS);
    }

    private static void bool(ModuleRegistry r, String key, String module, boolean on, String description) {
        r.define(SettingDefinition.bool(key, module, on, null, description));
    }

    private static void integer(ModuleRegistry r, String key, String module, long def, long min, long max, String description) {
        r.define(SettingDefinition.integer(key, module, def, min, max, null, description));
    }
}
