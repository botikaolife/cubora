package com.mcserver.discordbot.game.gameevent;

import com.mcserver.discordbot.game.arena.GameKind;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** The kinds of server events, each with its own switch {@code gameevents.<id>}, and what staff can set for each. Pure. */
public enum EventType {
    TOURNAMENT("Tournament", 0, "Sign up and fight through the rounds of an arena game.", Map.of("game", "duel")),
    HUNT("Treasure hunt", 15, "Find the hidden treasures. The number above your hotbar shows how far the next one is.", Map.of("count", "10", "radius", "60")),
    GOAL("Community goal", 1440, "Everyone works towards one number together.", Map.of("do", "mine", "what", "any", "amount", "1000")),
    BOSS("World boss", 15, "Beat a strong monster together. More damage, better place.", Map.of("mob", "zombie", "health", "300")),
    SEASON("Season", 14 * 1440, "Collect points in arenas and events until it ends.", Map.of());

    /** Monsters that make a fair boss: they fight on foot or at range and change no blocks. */
    public static final List<String> BOSSES = List.of("zombie", "husk", "drowned", "skeleton", "stray", "wither_skeleton", "vindicator", "pillager", "piglin_brute", "spider");
    public static final List<String> TASKS = List.of("mine", "kill", "fish");

    public final String label;
    /** Minutes it lasts unless staff say otherwise; 0 = until it is decided. */
    public final int minutes;
    public final String how;
    public final Map<String, String> defaults;

    EventType(String label, int minutes, String how, Map<String, String> defaults) {
        this.label = label;
        this.minutes = minutes;
        this.how = how;
        this.defaults = defaults;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public String settingKey() {
        return "gameevents." + id();
    }

    /** Happens at a place in the world. */
    public boolean hasPlace() {
        return this == HUNT || this == BOSS;
    }

    /** Goes on after a restart; the others are called off. */
    public boolean survivesRestart() {
        return this == GOAL || this == SEASON;
    }

    public static EventType find(String text) {
        for (EventType t : values()) if (t.id().equalsIgnoreCase(text)) return t;
        return null;
    }

    public Map<String, String> freshOptions() {
        return new LinkedHashMap<>(defaults);
    }

    /** Why a value does not fit an option, or null when it does. */
    public String problem(String key, String value) {
        if (!defaults.containsKey(key)) return defaults.isEmpty() ? "This event has no options like that." : "Options here: " + String.join(", ", defaults.keySet().stream().sorted().toList()) + ".";
        return switch (key) {
            case "game" -> {
                GameKind g = GameKind.find(value);
                yield g == null || g == GameKind.HIDESEEK ? "Pick a game with one winner: duel, ffa, sumo, spleef, tntrun or parkour." : null;
            }
            case "count" -> range(value, 1, 50);
            case "radius" -> range(value, 5, 500);
            case "amount" -> range(value, 1, 100_000_000);
            case "health" -> range(value, 20, 1000);
            case "do" -> TASKS.contains(value) ? null : "Pick one of: " + String.join(", ", TASKS) + ".";
            case "mob" -> BOSSES.contains(value) ? null : "Pick one of: " + String.join(", ", BOSSES) + ".";
            case "what" -> value.matches("[a-z0-9_]{2,48}") ? null : "Use a block, monster or fish name like diamond_ore, or any.";
            default -> null;
        };
    }

    private static String range(String value, long low, long high) {
        long n = value.matches("\\d{1,9}") ? Long.parseLong(value) : -1;
        return n >= low && n <= high ? null : "Use a number from " + low + " to " + high + ".";
    }
}
