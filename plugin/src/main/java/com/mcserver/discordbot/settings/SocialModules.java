package com.mcserver.discordbot.settings;

import java.util.List;

/** The MAJOR-V social modules: friends, parties and clans. Each works without the others. All ship switched off. */
public final class SocialModules {

    /** Ids in registration order. */
    public static final List<String> IDS = List.of("friends", "parties", "clans");

    private SocialModules() { }

    static void register(ModuleRegistry r) {
        module(r, "friends", "Friends", "Friend requests, a friend list, online notices and teleporting to friends: /friend.");
        integer(r, "friends.max", 100, 1, 1000, "Most friends one player may have.");
        integer(r, "friends.request-days", 30, 1, 365, "Days an unanswered friend request is kept.");
        bool(r, "friends.menu", true, "/friend opens a click menu (otherwise it writes the list in chat).");
        bool(r, "friends.notices", true, "Tells friends when a player joins or leaves (players can opt out).");
        bool(r, "friends.teleport", true, "/friend tp teleports to a friend who allows it, or asks them.");

        module(r, "parties", "Parties", "Small groups for playing together now, with chat and a call to the leader: /party.");
        integer(r, "parties.max-members", 8, 2, 100, "Players in one party.");
        integer(r, "parties.offline-minutes", 10, 1, 1440, "Minutes a member who disconnected keeps their place.");
        bool(r, "parties.menu", true, "/party opens a click menu (otherwise it writes the members in chat).");
        bool(r, "parties.chat", true, "/party chat.");
        bool(r, "parties.teleport", true, "/party tp, and /party summon to call everyone over.");
        bool(r, "parties.friendly-fire", false, "Party members can hurt each other.");

        module(r, "clans", "Clans", "Lasting groups with roles, homes, a bank, levels and leaderboards: /clan.");
        integer(r, "clans.create-cost", 0, 0, 1_000_000_000L, "Money it costs to start a clan (needs the economy module).");
        integer(r, "clans.max-members", 20, 2, 500, "Players in a level 1 clan.");
        integer(r, "clans.homes", 1, 0, 50, "Homes a level 1 clan may set (0 = no clan homes).");
        bool(r, "clans.menu", true, "/clan opens a click menu (otherwise it writes the clan in chat).");
        bool(r, "clans.chat", true, "/clan chat.");
        bool(r, "clans.chat-tag", true, "Shows the clan tag where the chat format has {clan}.");
        bool(r, "clans.bank", true, "A shared bank (needs the economy module).");
        bool(r, "clans.friendly-fire", true, "Leaders may let their members hurt each other; otherwise they never can.");
        bool(r, "clans.levels", true, "Kills give a clan XP and levels; levels give room for members and homes.");
        integer(r, "clans.max-level", 20, 1, 1000, "Highest clan level.");
        integer(r, "clans.members-per-level", 1, 0, 100, "Extra members each level allows.");
        integer(r, "clans.levels-per-home", 5, 0, 1000, "Levels for one more home (0 = never).");
        integer(r, "clans.xp-player-kill", 20, 0, 100_000, "Clan XP for killing a player from outside the clan.");
        integer(r, "clans.xp-monster-kill", 1, 0, 100_000, "Clan XP for killing a monster (not from a spawner).");
        integer(r, "clans.repeat-minutes", 10, 0, 10080, "Minutes before killing the same player gives clan XP again.");
        integer(r, "clans.keep-days", 30, 1, 3650, "Days a disbanded clan is kept so staff can bring it back.");
        integer(r, "clans.log-days", 90, 1, 3650, "Days the clan log is kept.");

        r.suggests("friends", "tpa");
        r.suggests("clans", "economy", "chat");
    }

    private static void module(ModuleRegistry r, String id, String name, String description) {
        r.register(new ModuleDefinition(id, name, description, ModuleSide.MINECRAFT, false, "gameplay." + id + ".enabled"));
    }

    private static void integer(ModuleRegistry r, String key, long def, long min, long max, String description) {
        r.define(SettingDefinition.integer(key, key.substring(0, key.indexOf('.')), def, min, max, null, description));
    }

    private static void bool(ModuleRegistry r, String key, boolean def, String description) {
        r.define(SettingDefinition.bool(key, key.substring(0, key.indexOf('.')), def, null, description));
    }
}
