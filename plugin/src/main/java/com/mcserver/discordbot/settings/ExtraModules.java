package com.mcserver.discordbot.settings;

import java.util.List;

/** Permission groups and chest shops: modules on top of the finished roadmap phases. Both ship switched off. */
public final class ExtraModules {

    /** Ids in registration order. */
    public static final List<String> IDS = List.of("groups", "chestshops");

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
