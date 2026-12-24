package com.mcserver.discordbot.game.worlds;

import com.mcserver.discordbot.game.twist.Twists;

import java.util.List;
import java.util.Locale;

/** Minecraft's own rules that can differ from world to world. Pure; {@link WorldsModule} applies them. */
enum WorldRule {
    PVP("Players can fight", "Players can hurt each other."),
    DIFFICULTY("Difficulty", "How strong monsters are and whether hunger hurts.", "peaceful", "easy", "normal", "hard"),
    KEEP_INVENTORY("Keep items on death", "Players keep their items and XP when they die."),
    ALWAYS_DAY("Always day", "The sun stays up."),
    CLEAR_WEATHER("Always good weather", "It never rains."),
    MONSTERS("Monsters", "Monsters appear on their own."),
    MOB_DAMAGE("Mobs change blocks", "Creepers and other mobs can break or take blocks."),
    FALL_DAMAGE("Fall damage", "Falling hurts."),
    /** The module {@code twists} acts on this one. */
    TWIST("Funny twist", "What is different here. Tick as many as you like, or let Random draw a new one from time to time.", Twists.choices());

    final String label;
    final String about;
    /** Empty for an on/off rule. */
    final List<String> options;

    WorldRule(String label, String about, String... options) {
        this.label = label;
        this.about = about;
        this.options = List.of(options);
    }

    String id() {
        return name().toLowerCase(Locale.ROOT).replace('_', '-');
    }

    static WorldRule find(String id) {
        for (WorldRule r : values()) if (r.id().equalsIgnoreCase(id)) return r;
        return null;
    }

    /** The value as it is stored, or null when it is not one of the rule's. */
    String read(String text) {
        String value = text.toLowerCase(Locale.ROOT);
        if (this == TWIST) return Twists.read(value);
        if (options.isEmpty()) return WorldBook.onOff(value) == null ? null : WorldBook.onOff(value) ? "on" : "off";
        return options.contains(value) ? value : null;
    }
}
