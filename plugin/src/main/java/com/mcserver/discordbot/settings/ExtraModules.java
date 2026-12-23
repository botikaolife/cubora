package com.mcserver.discordbot.settings;

import java.util.List;

/** Permission groups, chest shops and the hub: modules on top of the finished roadmap phases. All ship switched off. */
public final class ExtraModules {

    /** Ids in registration order. */
    public static final List<String> IDS = List.of("groups", "chestshops", "worlds", "hub");

    private ExtraModules() { }

    static void register(ModuleRegistry r) {
        module(r, "groups", "Permission groups", "Groups with permissions, also for a limited time: /group. Not needed with LuckPerms.");
        integer(r, "groups.notice-days", 3, 0, 365, "Players hear at joining that a group ends within this many days (0 = on the last day only).");

        module(r, "chestshops", "Chest shops", "Players sell and buy items from a chest with a sign: /chestshop.");
        integer(r, "chestshops.max-per-player", 10, 1, 10_000, "Shops one player may have.");
        integer(r, "chestshops.tax-percent", 0, 0, 90, "Percent of a sale that the shop owner does not get.");
        integer(r, "chestshops.create-cost", 0, 0, 1_000_000_000L, "Money it costs to make a shop.");
        bool(r, "chestshops.notify", true, "Owners hear about sales at once, and at joining what was sold while they were away.");
        bool(r, "chestshops.find", true, "/chestshop find shows everyone where an item is sold or bought.");
        integer(r, "chestshops.log-days", 90, 1, 3650, "Days the list of sales is kept.");
        r.requires("chestshops", "economy");

        module(r, "worlds", "Worlds", "Several worlds on one server, each with its own features, rules and items: /worlds.");
        bool(r, "worlds.lobby", true, "The first extra world also switches on the hub and builds it.");
        bool(r, "worlds.separate-items", true, "Every world has its own items, ender chest, XP and health. Creative worlds always do.");

        module(r, "hub", "Hub", "A lobby world with figures for the game modes and an endless parkour: /hub.");
        bool(r, "hub.on-join", true, "Players arrive at the hub when they join. The hub remembers where they were.");
        bool(r, "hub.auto-npcs", true, "Game modes that are switched on get a figure in the ready-made hub by themselves.");
        bool(r, "hub.protect", true, "Nobody can change the ready-made hub, except staff with /hub edit.");
        bool(r, "hub.parkour", true, "The endless parkour, where new blocks appear as you jump.");
        bool(r, "hub.parkour-announce", true, "Everyone at the hub hears about a new parkour record.");
        r.define(SettingDefinition.string("hub.welcome", "hub", "&b&lWelcome!", 100, null, "The floating text at the fountain, with & colours."));
        r.suggests("worlds", "hub");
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
