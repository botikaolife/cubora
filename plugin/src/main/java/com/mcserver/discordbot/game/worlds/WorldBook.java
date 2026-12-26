package com.mcserver.discordbot.game.worlds;

import com.mcserver.discordbot.game.mode.ModeWorlds;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * Which game worlds there are and which features work in each. A game world is an overworld together with its Nether
 * and End. The server's own first world is always there; worlds nobody here made count as part of it. Pure, main thread.
 */
final class WorldBook {

    /** How the folder of every world starts that this module makes. */
    static final String PREFIX = "cubora_";
    static final String MAIN = "survival";
    static final String ROUND = "round";
    /** What the hub counts as. It is in no list, and its features are fixed. */
    static final String LOBBY = "lobby";

    /** Features that can differ from world to world. All others are for the whole server. */
    static final List<String> FEATURES = List.of("homes", "warps", "tpa", "rtp", "economy", "trade", "kits", "claims", "protection", "blocklog", "rewards", "banknotes", "shop",
            "chestshops", "bounties", "bank", "auction", "jobs", "quests", "achievements", "seasons", "crates", "backpacks", "workstations", "panel", "combatlog", "hearts", "hardcore", "factions", "roleplay", "twists", "sheep", "oneblock", "oldcombat", "unlocks");

    private static final Set<String> LOBBY_OFF = Set.of("rtp", "economy", "bank", "auction", "bounties", "trade", "kits", "rewards", "quests", "claims", "banknotes", "shop", "chestshops", "jobs", "crates", "backpacks", "workstations", "combatlog", "hearts", "hardcore", "factions", "oneblock", "unlocks");

    /** @param world the overworld's name on the server */
    record Entry(String id, String name, WorldKind kind, String world, boolean removed) {
        boolean main() {
            return id.equals(MAIN);
        }

        List<String> worlds() {
            return main() || kind.dimensions ? List.of(world, world + "_nether", world + "_the_end") : List.of(world);
        }

        /** Made by this module, not the server's first world. The main one can be too, once its map was made anew. */
        boolean made() {
            return !main() || world.startsWith(PREFIX);
        }

        Entry named(String now) {
            return new Entry(id, now, kind, world, removed);
        }

        Entry removed(boolean now) {
            return new Entry(id, name, kind, world, now);
        }
    }

    private final Function<String, List<String>> requirements;
    private final Map<String, Entry> entries = new LinkedHashMap<>();
    private final Map<String, Entry> byWorld = new HashMap<>();
    private final Map<String, Set<String>> off = new HashMap<>();
    private final Map<String, Map<String, String>> rules = new HashMap<>();

    /** @param requirements what a module needs, by its id */
    WorldBook(Function<String, List<String>> requirements) {
        this.requirements = requirements;
    }

    void clear() {
        entries.clear();
        byWorld.clear();
        off.clear();
        rules.clear();
    }

    void put(Entry e) {
        entries.put(e.id(), e);
        byWorld.clear();
        for (Entry one : entries.values()) if (!one.removed()) for (String w : one.worlds()) byWorld.put(w, one);
    }

    void forget(String id) {
        entries.remove(id);
        off.remove(id);
        rules.remove(id);
        List<Entry> rest = List.copyOf(entries.values());
        byWorld.clear();
        for (Entry one : rest) if (!one.removed()) for (String w : one.worlds()) byWorld.put(w, one);
    }

    Entry get(String id) {
        return entries.get(id.toLowerCase(Locale.ROOT));
    }

    Entry main() {
        return entries.get(MAIN);
    }

    Collection<Entry> all() {
        return entries.values();
    }

    List<Entry> open() {
        return entries.values().stream().filter(e -> !e.removed()).toList();
    }

    Entry find(WorldKind kind) {
        for (Entry e : entries.values()) if (e.kind() == kind) return e;
        return null;
    }

    /** The game world a world belongs to; null for the hub. */
    Entry of(String world) {
        if (world.equals(ModeWorlds.hub())) return null;
        return byWorld.getOrDefault(world, main());
    }

    String idOf(String world) {
        Entry e = of(world);
        return e == null ? LOBBY : e.id();
    }

    /**
     * Whose items players carry there. A world that was made anew gets a new name for them, so everyone starts with
     * nothing, also who is not online; what they had stays stored under the old one.
     */
    String itemsOf(Entry e) {
        if (e == null) return LOBBY;
        int round = round(e.id());
        return round < 2 ? e.id() : e.id() + "#" + round;
    }

    /** How often the world was started, 1 at first. */
    int round(String id) {
        String stored = rule(id, ROUND);
        return stored == null || !stored.matches("\\d{1,6}") ? 1 : Integer.parseInt(stored);
    }

    // ---- features

    /** Is this feature, or something it needs, switched off in this world? */
    boolean off(String world, String module) {
        if (!FEATURES.contains(module)) return false;
        Entry e = of(world);
        return e == null ? LOBBY_OFF.contains(module) : offIn(e, module);
    }

    boolean offIn(Entry e, String module) {
        if (!FEATURES.contains(module)) return false;
        if (e.kind().locked(module) || off.getOrDefault(e.id(), Set.of()).contains(module)) return true;
        for (String need : requirements.apply(module)) if (offIn(e, need)) return true;
        return false;
    }

    boolean offEverywhere(String module) {
        return open().stream().allMatch(e -> offIn(e, module));
    }

    /** What was switched for a world by itself, without what follows from it. */
    Set<String> switchedOff(String id) {
        return Set.copyOf(off.getOrDefault(id, Set.of()));
    }

    void set(String id, String module, boolean on) {
        Set<String> list = off.computeIfAbsent(id, k -> new HashSet<>());
        if (on) list.remove(module);
        else list.add(module);
    }

    /** The feature and everything it needs that can differ per world, what is needed first. */
    List<String> withNeeds(String module) {
        List<String> out = new ArrayList<>();
        for (String need : requirements.apply(module)) for (String one : withNeeds(need)) if (!out.contains(one)) out.add(one);
        out.add(module);
        return out;
    }

    // ---- rules

    String rule(String id, String rule) {
        return rules.getOrDefault(id, Map.of()).get(rule);
    }

    void rule(String id, String rule, String value) {
        rules.computeIfAbsent(id, k -> new HashMap<>()).put(rule, value);
    }

    static Boolean onOff(String text) {
        return switch (text.toLowerCase(Locale.ROOT)) {
            case "on", "true", "yes" -> true;
            case "off", "false", "no" -> false;
            default -> null;
        };
    }

    /** Lower case letters, digits, - and _, at most 24: it becomes part of a folder name. */
    static boolean validId(String id) {
        return id.matches("[a-z0-9][a-z0-9_-]{0,23}") && !id.equals(LOBBY) && !id.endsWith("_nether") && !id.endsWith("_the_end");
    }
}
