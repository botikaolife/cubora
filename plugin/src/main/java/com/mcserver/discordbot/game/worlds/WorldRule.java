package com.mcserver.discordbot.game.worlds;

import com.mcserver.discordbot.game.twist.Twists;

import java.util.List;
import java.util.Locale;

/** Minecraft's own rules that can differ from world to world. Pure; {@link WorldsModule} applies them. */
enum WorldRule {
    PVP("Players can fight", "Players can hurt each other."),
    DIFFICULTY("Difficulty", "How strong monsters are and whether hunger hurts.", "peaceful", "easy", "normal", "hard"),
    KEEP_INVENTORY("Keep inventory", "Players keep their items and XP when they die."),
    /** The module {@code mainrules} acts on these two. */
    NETHER("Nether open", "Players can go to the Nether. Off: portals and commands don't lead there, and who is inside is brought out."),
    END("End open", "Players can go to the End. Off: portals and commands don't lead there, and who is inside is brought out."),
    ALWAYS_DAY("Always day", "The sun stays up."),
    CLEAR_WEATHER("Always good weather", "It never rains."),
    MONSTERS("Monsters", "Monsters appear on their own."),
    MOB_DAMAGE("Mobs change blocks", "Creepers and other mobs can break or take blocks."),
    FALL_DAMAGE("Fall damage", "Falling hurts."),
    /** {@code BlastGuard} acts on this one. Off where people build in creative mode, until somebody changes it. */
    EXPLOSIONS("TNT and explosions", "TNT can be lit and explosions do harm. Off: nothing explodes here, also not from dispensers or minecarts with TNT."),
    /** The module {@code twists} acts on this one. */
    TWIST("Challenge", "What is different here once somebody starts it. Tick as many as you like, or let Random draw a new one from time to time.", Twists.choices()),
    /** Kept in the setting {@code islands.together}, so it also holds without this module. */
    ISLANDS("Islands", "Whether friends start on one island together or everyone gets their own. Who has an island already keeps it.", "together", "own"),
    /** Kept in the setting {@code oneblock.together}. */
    ONEBLOCK("One Block islands", "One block and one island for everyone together, or a block and an island for each player.", "together", "own"),
    /** The module {@code protection} acts on this one, and is switched on and off with it. */
    SPAWN_PROTECTION("Spawn protection", "How many blocks around the spawn only operators can build. Off: everyone can build everywhere.", "off", "8", "16", "32", "64", "128");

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

    /** Does this rule mean anything in such a world? */
    boolean fits(WorldKind kind) {
        return switch (this) {
            case NETHER, END -> kind.dimensions && kind != WorldKind.MANHUNT;
            case ISLANDS -> kind == WorldKind.SKYBLOCK;
            case ONEBLOCK -> kind == WorldKind.ONEBLOCK;
            case SPAWN_PROTECTION -> kind != WorldKind.SKYBLOCK && kind != WorldKind.PLOTS && kind != WorldKind.MANHUNT && kind != WorldKind.ONEBLOCK;
            default -> true;
        };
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
