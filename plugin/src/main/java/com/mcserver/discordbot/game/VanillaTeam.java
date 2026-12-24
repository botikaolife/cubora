package com.mcserver.discordbot.game;

import java.util.Locale;
import java.util.Set;

/** Tells Minecraft's scoreboard {@code /team} from Cubora's teams, which took its name. Pure. */
final class VanillaTeam {

    /** Subcommands Cubora's teams do not have. */
    private static final Set<String> OPERATORS = Set.of("add", "empty", "modify", "remove", "list");

    private VanillaTeam() { }

    /**
     * @param player false for the console, command blocks and functions
     * @param mayUse whether the sender may use Minecraft's command
     */
    static boolean meant(boolean player, boolean mayUse, String[] args) {
        if (!mayUse || args.length == 0) return false;
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (OPERATORS.contains(sub)) return true;
        // join <team> <members> and leave <members> are Minecraft's; a player's join <team> and leave are ours.
        return sub.equals("join") ? !player || args.length > 2 : sub.equals("leave") && args.length > 1;
    }
}
