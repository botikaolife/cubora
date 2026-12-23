package com.mcserver.discordbot.game.worlds;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** The kinds of world the worlds module can make, and what each starts with. Pure. */
public enum WorldKind {
    SURVIVAL("Survival", "An ordinary Minecraft world with its own Nether and End", "villager", "GRASS_BLOCK", null, false, true, Set.of(), Map.of()),
    LIFESTEAL("Lifesteal", "Survival where every kill takes a heart", "vindicator", "REDSTONE", "hearts", false, true, Set.of("claims", "backpacks"), Map.of("pvp", "on")),
    HARDCORE("Hardcore", "Survival with only a few lives", "wither_skeleton", "WITHER_SKELETON_SKULL", "hardcore", false, true,
            Set.of("homes", "rtp", "backpacks", "economy"), Map.of("difficulty", "hard")),
    CREATIVE("Creative", "Flat land where everyone builds freely", "sheep", "BRICKS", null, true, false,
            Set.of("economy", "claims", "protection", "achievements"), Map.of("pvp", "off", "monsters", "off", "mob-damage", "off", "always-day", "on", "clear-weather", "on")),
    PLOTS("Plots", "Creative building on a plot of your own", "sheep", "BRICKS", "plots", true, false,
            Set.of("economy", "claims", "protection", "achievements"), Map.of("pvp", "off", "monsters", "off", "mob-damage", "off", "always-day", "on", "clear-weather", "on")),
    SKYBLOCK("Skyblock", "Every team grows its own island in the sky", "turtle", "OAK_SAPLING", "islands", false, false,
            Set.of("economy", "claims", "protection", "rtp", "backpacks"), Map.of());

    /** Modules that make a mode of their own: in a new world only the one its kind needs is on. */
    static final Set<String> MODES = Set.of("hearts", "hardcore", "factions", "roleplay");
    /** Where items are free these would turn them into money, or carry them into another world. */
    static final Set<String> NOT_WITH_FREE_ITEMS = Set.of("shop", "chestshops", "auction", "banknotes", "backpacks", "crates", "hearts", "hardcore");

    final String label;
    final String about;
    /** The mob of its figure in the hub. */
    final String look;
    final String icon;
    /** The module without which this world makes no sense, or null. */
    final String needs;
    final boolean creative;
    final boolean dimensions;
    /** Features that are off here when the world is made, besides {@link #MODES}. What needs one of them is off too. */
    final Set<String> without;
    final Map<String, String> rules;

    WorldKind(String label, String about, String look, String icon, String needs, boolean creative, boolean dimensions, Set<String> without, Map<String, String> rules) {
        this.label = label;
        this.about = about;
        this.look = look;
        this.icon = icon;
        this.needs = needs;
        this.creative = creative;
        this.dimensions = dimensions;
        this.without = without;
        this.rules = rules;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** Plots and islands live in one world each, which their module owns. */
    boolean many() {
        return this != PLOTS && this != SKYBLOCK;
    }

    boolean locked(String module) {
        return creative && NOT_WITH_FREE_ITEMS.contains(module);
    }

    static WorldKind find(String id) {
        for (WorldKind k : values()) if (k.id().equalsIgnoreCase(id)) return k;
        return null;
    }

    static List<String> ids() {
        return java.util.Arrays.stream(values()).map(WorldKind::id).toList();
    }
}
