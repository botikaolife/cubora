package com.mcserver.discordbot.settings;

import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Starting points for the Minecraft {@code /setup} wizard. A preset names the Minecraft modules that should be
 * ON; every other Minecraft module is switched OFF. Discord modules are never part of a preset. {@link #KEEP}
 * changes nothing. Pure data, so it is unit tested against {@link ModuleCatalog}.
 */
public final class SetupPresets {

    /** @param modules ids that end up on; null means "leave every module as it is" */
    public record Preset(String id, String name, String description, Set<String> modules) {
        public boolean keepsCurrent() {
            return modules == null;
        }
    }

    public static final String KEEP_ID = "keep";

    public static final Preset KEEP = new Preset(KEEP_ID, "Keep what I have",
            "Change nothing yet; review the modules and adjust single ones.", null);

    private static final List<Preset> ALL = List.of(
            KEEP,
            new Preset("full", "Full survival",
                    "Everything: teleports, the full economy (daily rewards, shop, bank, auctions, banknotes, bounties, jobs, quests, achievements, seasons, crates, double ender chest, workstation commands, an on-screen panel, combat log protection), trading, friends, parties, teams, chest shops, permission groups, a hub, arenas, events, automations, custom commands and menus, health, backups, security, join protection, personal data, kits, stats, moderation, logs, social, mail, chat, staff tools, reports, appeals, claims and block history.",
                    Set.of("homes", "warps", "spawn", "tpa", "rtp", "economy", "trade", "kits", "stats", "moderation", "activity", "announcements", "protection",
                            "adminutils", "social", "mail", "chat", "chatfilter", "visuals", "staff", "reports", "appeals", "mainrules", "claims", "blocklog",
                            "rewards", "banknotes", "shop", "bounties", "bank", "auction", "jobs", "quests", "achievements",
                            "seasons", "crates", "backpacks", "workstations", "panel", "combatlog", "friends", "parties", "clans", "groups", "chestshops", "hub", "arenas", "gameevents",
                            "bundles", "menus", "automation", "customcommands",
                            "health", "backups", "security", "joinguard", "privacy")),
            new Preset("essentials", "Essentials",
                    "Homes, warps, spawn, teleport requests, stats, moderation, logs, announcements, spawn protection, social, mail, admin and staff tools, reports and appeals. No money, trading, kits, random teleport, claims or chat changes.",
                    Set.of("homes", "warps", "spawn", "tpa", "stats", "moderation", "activity", "announcements", "protection",
                            "adminutils", "social", "mail", "staff", "reports", "appeals", "mainrules")),
            new Preset("protected", "Protected SMP",
                    "Essentials plus land claims, block history with rollbacks and the chat filter, for public survival servers.",
                    Set.of("homes", "warps", "spawn", "tpa", "stats", "moderation", "activity", "announcements", "protection",
                            "adminutils", "social", "mail", "staff", "reports", "appeals", "mainrules", "claims", "blocklog", "chatfilter")),
            new Preset("minimal", "Minimal",
                    "Only homes and /spawn. Everything else stays off.",
                    Set.of("homes", "spawn")));

    private SetupPresets() { }

    public static List<Preset> all() {
        return ALL;
    }

    /** The preset with this id (any case), or null. */
    public static Preset find(String id) {
        if (id == null) return null;
        String wanted = id.toLowerCase(Locale.ROOT);
        return ALL.stream().filter(p -> p.id().equals(wanted)).findFirst().orElse(null);
    }
}
