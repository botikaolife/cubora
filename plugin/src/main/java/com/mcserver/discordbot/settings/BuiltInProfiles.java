package com.mcserver.discordbot.settings;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * The server profiles that ship with Cubora. Each names every Minecraft module (on or off) plus the few values that
 * make the style work; {@code vanilla} switches everything off;
 * {@code custom} names nothing and is the empty start for an owner's own profile. They are plain
 * settings over the shared modules: after applying one, anything can be changed.
 */
public final class BuiltInProfiles {

    /** Modules every ready-made server style starts with. */
    private static final Set<String> BASE = Set.of("spawn", "stats", "moderation", "activity", "announcements", "protection", "adminutils",
            "social", "mail", "staff", "reports", "appeals");

    /** Every Minecraft module off; the launcher applies it at the first start of a server. */
    static final String VANILLA = "vanilla";

    private record Preset(String id, String name, String description, List<String> extra, Map<String, String> values) { }

    private static final List<Preset> PRESETS = List.of(
            new Preset("friends", "Friends SMP", "A small private server: homes, teleports, light trading and kits, and nobody loses items on death. Pair it with the whitelist; /wlrequests shows who asked to join.",
                    List.of("homes", "warps", "tpa", "rtp", "economy", "trade", "kits", "worldrules", "backpacks", "workstations", "panel", "friends", "parties"),
                    Map.of("worldrules.keep-inventory-worlds", "*")),
            new Preset("creator", "YouTuber / Creator SMP", "For a creator and their community: claims, block history, the chat filter and staff tools, with social spy off. Private access runs through the whitelist and /maintenance.",
                    List.of("homes", "warps", "tpa", "economy", "trade", "chat", "chatfilter", "visuals", "claims", "blocklog", "achievements", "friends", "parties", "clans"),
                    Map.of("social.socialspy", "false", "blocklog.containers", "true")),
            new Preset("lifesteal", "Lifesteal", "PvP survival where kills take hearts and the last heart eliminates you. Homes and requests stay; claims are off so nobody hides.",
                    List.of("homes", "tpa", "rtp", "economy", "trade", "shop", "auction", "bounties", "hearts", "blocklog", "chatfilter", "friends", "parties", "clans"),
                    Map.of("hearts.start", "10", "hearts.max", "20", "hearts.combat-log", "true")),
            new Preset("survival", "Survival", "A public economy survival server with claims, shop, chest shops, auctions, jobs, quests and seasons.",
                    List.of("homes", "warps", "tpa", "rtp", "economy", "trade", "kits", "chat", "chatfilter", "claims", "blocklog", "rewards", "banknotes",
                            "shop", "bank", "auction", "jobs", "quests", "achievements", "seasons", "crates", "backpacks", "workstations", "panel", "friends", "parties", "clans", "chestshops"), Map.of()),
            new Preset("hardcore", "Hardcore", "Three lives, no homes, no random teleport and no money. The last death turns you into a spectator.",
                    List.of("hardcore", "blocklog", "chatfilter", "friends", "parties"), Map.of("hardcore.lives", "3", "hardcore.zero-spectate", "true", "hardcore.zero-ban", "false", "friends.teleport", "false", "parties.teleport", "false")),
            new Preset("creative", "Creative / Building", "Plots in creative mode with trust and reset, no PvP and no money. Create the plot world with /plot admin createworld.",
                    List.of("warps", "tpa", "chat", "chatfilter", "blocklog", "plots", "worldrules", "friends"),
                    Map.of("plots.creative", "true", "worldrules.pvp-off-worlds", "*", "worldrules.no-explosion-worlds", "*", "worldrules.no-hunger-worlds", "*")),
            new Preset("factions", "Factions", "Factions with land and power, bounties, a shop and an auction house. Raiding is a separate switch, off at first.",
                    List.of("homes", "warps", "tpa", "rtp", "economy", "trade", "shop", "auction", "bounties", "kits", "factions", "blocklog", "chatfilter", "friends", "parties"),
                    Map.of("factions.raids", "false")),
            new Preset("skyblock", "Skyblock", "Every team grows its own island, with challenges, upgrades, a shop and jobs. Create the island world with /island admin createworld.",
                    List.of("warps", "tpa", "economy", "trade", "shop", "bank", "auction", "jobs", "quests", "rewards", "islands", "chatfilter", "friends", "parties"),
                    Map.of("islands.void-rescue", "true", "islands.pvp", "false")),
            new Preset("prison", "Prison", "Mines that refill, a rank ladder and prestige, with selling, quests and crates. No homes, random teleport or teleport requests.",
                    List.of("warps", "economy", "trade", "shop", "bank", "auction", "quests", "rewards", "crates", "backpacks", "workstations", "panel", "kits", "mines", "chat", "chatfilter", "friends", "parties", "clans"),
                    Map.of("mines.prestige", "true", "clans.homes", "0", "friends.teleport", "false", "parties.teleport", "false")),
            new Preset("minigames", "Minigames", "A lobby server: arenas with queues and duels, events, warps, kits, statistics and achievements, no monsters, hunger or block damage. Make the lobby with /hub build and arenas with /hub games.",
                    List.of("warps", "economy", "kits", "achievements", "chat", "chatfilter", "visuals", "worldrules", "friends", "parties", "arenas", "gameevents", "hub"),
                    Map.of("worldrules.no-hunger-worlds", "*", "worldrules.no-monster-worlds", "*", "worldrules.no-explosion-worlds", "*",
                            "friends.teleport", "false", "parties.teleport", "false")),
            new Preset("events", "Events", "For servers that open for events: tournaments, treasure hunts, goals and bosses with /gameevent, arenas, warps, kits and rewards, items kept on death.",
                    List.of("warps", "tpa", "economy", "kits", "rewards", "crates", "achievements", "chat", "chatfilter", "visuals", "worldrules", "friends", "parties", "arenas", "gameevents"),
                    Map.of("worldrules.keep-inventory-worlds", "*")),
            new Preset("roleplay", "Roleplay", "Characters, local in-character chat, emotes and dice, with jobs, money and claims. No random teleport and no homes.",
                    List.of("warps", "economy", "trade", "jobs", "shop", "claims", "roleplay", "chatfilter", "blocklog", "friends", "parties"),
                    Map.of("roleplay.chat", "true", "roleplay.local-radius", "30", "friends.teleport", "false", "parties.teleport", "false")));

    private BuiltInProfiles() { }

    public static List<ServerProfile> all(ModuleRegistry registry) {
        List<ServerProfile> out = new ArrayList<>();
        for (Preset p : PRESETS) {
            Set<String> on = new TreeSet<>(BASE);
            on.addAll(p.extra());
            Map<String, String> values = new LinkedHashMap<>();
            for (ModuleDefinition m : registry.modules()) {
                if (ConnectModules.IDS.contains(m.id()) && on.containsAll(registry.requirements(m.id()))) continue;
                if (List.of("worlds", "twists", "manhunt", "oneblock", "login", "skins").contains(m.id())) continue; // which worlds there are, and who may come in, is no question of style
                if (m.side() == ModuleSide.MINECRAFT) values.put(m.enabledKey(), Boolean.toString(on.contains(m.id())));
            }
            for (String key : new TreeSet<>(p.values().keySet())) {
                if (registry.setting(key) != null) values.put(key, p.values().get(key));
            }
            out.add(new ServerProfile(p.id(), p.name(), p.description(), "", values));
        }
        Map<String, String> off = new LinkedHashMap<>();
        for (ModuleDefinition m : registry.modules()) {
            if (m.side() == ModuleSide.MINECRAFT && !List.of("worlds", "login", "skins").contains(m.id())) off.put(m.enabledKey(), "false");
        }
        out.add(new ServerProfile(VANILLA, "Vanilla", "Plain Minecraft: every extra is off. The launcher starts new servers with it.", "", off));
        out.add(new ServerProfile("custom", "Custom", "An empty profile that changes nothing. Clone it and add only what you want.", "", Map.of()));
        return out;
    }

    /** Mistakes in the built-in list for this registry: unknown names, bad values, missing needs, conflicts. Empty when fine. */
    static List<String> validate(ModuleRegistry registry) {
        List<String> out = new ArrayList<>();
        for (Preset p : PRESETS) {
            Set<String> on = new TreeSet<>(BASE);
            on.addAll(p.extra());
            for (String id : on) {
                if (registry.module(id) == null) {
                    out.add(p.id() + ": unknown module " + id);
                    continue;
                }
                for (String need : registry.requirements(id)) if (!on.contains(need)) out.add(p.id() + ": " + id + " needs " + need);
                for (String other : registry.conflicts(id)) if (on.contains(other)) out.add(p.id() + ": " + id + " conflicts with " + other);
            }
            for (Map.Entry<String, String> e : p.values().entrySet()) {
                SettingDefinition def = registry.setting(e.getKey());
                if (def == null || !ProfileCodec.allowed(registry, e.getKey())) out.add(p.id() + ": bad setting " + e.getKey());
                else if (!on.contains(def.moduleId())) out.add(p.id() + ": sets " + e.getKey() + " but " + def.moduleId() + " is off");
                else if (!def.type().normalise(e.getKey(), e.getValue(), def.min(), def.max()).equals(e.getValue())) out.add(p.id() + ": " + e.getKey());
            }
        }
        return out;
    }
}
