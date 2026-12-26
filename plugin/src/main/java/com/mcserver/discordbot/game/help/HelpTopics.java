package com.mcserver.discordbot.game.help;

import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;

/**
 * Which topic each Minecraft command is listed under, and which module switches it. Pure, so it is unit tested
 * without a server. Usage, description and permission are read from plugin.yml at runtime, not repeated here.
 */
public final class HelpTopics {

    /** {@code module} is null for commands no module switch turns off. */
    public record Entry(String command, String module) { }

    public record Topic(String id, String title, String icon, List<Entry> entries) { }

    private static final List<Topic> ALL = List.of(
            new Topic("homes", "Homes", "RED_BED",
                    of("homes", "sethome", "home", "homes", "delhome", "renamehome")),
            new Topic("teleport", "Teleport", "ENDER_PEARL", join(
                    of("warps", "warp", "warps", "setwarp", "delwarp"),
                    of("spawn", "spawn", "setspawn"),
                    of("hub", "hub"),
                    of("worlds", "worlds"),
                    of("tpa", "tpa", "tpahere", "tpaccept", "tpdeny", "tpcancel"),
                    of(null, "back"),
                    of("rtp", "rtp"))),
            new Topic("economy", "Money and trading", "GOLD_INGOT", join(
                    of("economy", "balance", "pay", "baltop", "transactions", "eco", "ecolog"),
                    of("trade", "trade"),
                    of("rewards", "daily"),
                    of("banknotes", "withdraw"),
                    of("shop", "shop", "sell"),
                    of("chestshops", "chestshop"),
                    of("bounties", "bounty"),
                    of("bank", "bank"),
                    of("auction", "ah"),
                    of(null, "collect"))),
            new Topic("progress", "Jobs, quests and rewards", "EXPERIENCE_BOTTLE", join(
                    of("jobs", "jobs"),
                    of("quests", "quests"),
                    of("achievements", "achievements"),
                    of("seasons", "season"),
                    of("crates", "crate"),
                    of("backpacks", "enderchest"),
                    of("workstations", "workbench", "anvil", "smithing", "stonecutter", "loom", "cartography", "grindstone"),
                    of("unlocks", "unlocks"),
                    of("panel", "panel"))),
            new Topic("kits", "Kits and ranks", "CHEST", join(of("kits", "kit", "kits", "kitreset"), of(null, "ranks"), of("groups", "group"))),
            new Topic("players", "Profiles and stats", "PLAYER_HEAD",
                    of("stats", "profile", "stats", "playtime", "seen")),
            new Topic("account", "Discord and PvP", "IRON_SWORD",
                    join(of(null, "link", "unlink", "incall", "pvp"), of("eventsync", "events"))),
            new Topic("social", "Messages and chat", "WRITABLE_BOOK", join(
                    of("social", "msg", "reply", "ignore", "nick", "msgtoggle", "socialspy"),
                    of("mail", "mail"),
                    of("chat", "channel"))),
            new Topic("groups", "Friends, parties, teams and your data", "TOTEM_OF_UNDYING", join(
                    of("friends", "friend"),
                    of("parties", "party"),
                    of("clans", "team"),
                    of("privacy", "mydata"),
                    of("login", "password", "login"))),
            new Topic("play", "Games and events", "FIREWORK_ROCKET", join(
                    of("arenas", "arena", "duel"),
                    of("manhunt", "manhunt"),
                    of("twists", "twist"),
                    of("sheep", "sheep"),
                    of("troll", "troll"),
                    of("sounds", "sounds"),
                    of("gameevents", "gameevent"),
                    of("menus", "menu"))),
            new Topic("land", "Land claims", "GRASS_BLOCK",
                    of("claims", "claim", "unclaim", "trust", "untrust", "claims", "claimflag")),
            new Topic("modes", "Game modes", "NETHER_STAR", join(
                    of("hearts", "hearts"),
                    of("hardcore", "lives"),
                    of("plots", "plot"),
                    of("islands", "island", "skillissue"),
                    of("mines", "mine", "rankup", "prestige"),
                    of("factions", "faction"),
                    of("roleplay", "character", "ooc", "emote", "roll"))),
            new Topic("reports", "Reports and appeals", "BELL", join(
                    of("reports", "report", "reports"),
                    of("appeals", "appeal", "appeals"))),
            new Topic("tools", "Admin tools", "DIAMOND_PICKAXE",
                    of("adminutils", "fly", "gamemode", "heal", "feed", "god", "speed", "repair", "hat",
                            "invsee", "near", "tpto", "tphere", "sky")),
            new Topic("staff", "Staff", "SHIELD", join(
                    of("staff", "vanish", "staffchat", "maintenance", "restartwarn", "wlrequests"),
                    of("blocklog", "blocklog"),
                    of("security", "security"),
                    of("joinguard", "joinguard"),
                    of("privacy", "datarequests"),
                    of(null, "audit"))),
            new Topic("admin", "Administration", "COMMAND_BLOCK", join(
                    of(null, "cubora", "settings", "setup", "profiles", "integrations"),
                    of("language", "messages"),
                    of("datamove", "datamove"),
                    of("automation", "automation"),
                    of("customcommands", "customcommand"),
                    of("bundles", "bundle"),
                    of("health", "health"),
                    of("backups", "backup"),
                    of("mainrules", "keepinventory", "nether", "end"),
                    of("worldrules", "worldrules"),
                    of("moderation", "mute", "unmute", "warn", "punishments", "freeze", "unfreeze", "kick", "ban", "tempban", "unban", "modhistory"),
                    of("activity", "activity"),
                    of("announcements", "announcements"),
                    of("protection", "protection"))));

    private HelpTopics() { }

    public static List<Topic> all() {
        return ALL;
    }

    /** The topic with this id (any case), or null. */
    public static Topic find(String id) {
        String wanted = id.toLowerCase(Locale.ROOT);
        return ALL.stream().filter(t -> t.id().equals(wanted)).findFirst().orElse(null);
    }

    /** Topics reduced to the entries {@code visible} accepts; topics left empty are dropped. */
    public static List<Topic> visible(Predicate<Entry> visible) {
        return ALL.stream()
                .map(t -> new Topic(t.id(), t.title(), t.icon(), t.entries().stream().filter(visible).toList()))
                .filter(t -> !t.entries().isEmpty())
                .toList();
    }

    private static List<Entry> of(String module, String... commands) {
        return java.util.Arrays.stream(commands).map(c -> new Entry(c, module)).toList();
    }

    @SafeVarargs
    private static List<Entry> join(List<Entry>... lists) {
        return java.util.Arrays.stream(lists).flatMap(List::stream).toList();
    }
}
