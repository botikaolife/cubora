package com.mcserver.discordbot.commands;

import java.util.Set;
import java.util.function.Consumer;

/**
 * The one rule for text Discord limits to 100 characters (command, option, subcommand and select-menu descriptions).
 * Pure: no Discord types, so it is unit tested without JDA.
 *
 * Text that fits is returned unchanged. Text that does not is cut and a warning naming the owner is sent to the
 * caller's sink, so a cut is never silent. {@code SlashDescriptionSourceTest} fails the build before any shipped
 * literal can reach that cut.
 */
public final class SlashText {

    /** Discord's limit for a command, option, subcommand or select-option description. */
    public static final int MAX_DESCRIPTION = 100;

    /** Used when a description is missing: Discord refuses an empty one and would reject the whole command set. */
    public static final String MISSING = "No description";

    /**
     * The commands that describe their own slash form ({@link SlashCapable}) and so have no {@link SlashSpecs} entry.
     * A test compares this list with the classes that implement {@code SlashCapable}.
     */
    public static final Set<String> NATIVE_COMMANDS = Set.of("help", "stats", "ping", "rank", "leaderboard", "ticket", "setup",
            // community modules
            "modules", "verify", "rolemenu", "profile", "case", "antiraid", "logs", "tickets", "giveaway", "suggestion",
            "starboard", "event", "application", "voice", "statusboard",
            // cross-platform modules
            "link", "player", "ranksync", "modsync", "mcappeal", "notify", "mcfeeds", "money", "remote",
            // friends, parties and clans
            "team",
            // arenas and events
            "gameevent",
            // automations and custom commands
            "automation",
            // operations
            "ops", "mydata", "settings", "settingvote");

    private SlashText() { }

    /** True when Discord accepts the text as a description. */
    public static boolean fits(String text) {
        return text != null && !text.isBlank() && text.length() <= MAX_DESCRIPTION;
    }

    /**
     * A description Discord accepts. {@code owner} names where it came from (for example {@code /ban option reason})
     * and is only used in the warning.
     */
    public static String fit(String owner, String text, Consumer<String> warn) {
        if (text == null || text.isBlank()) {
            warn.accept(owner + ": description is empty, using \"" + MISSING + "\"");
            return MISSING;
        }
        if (text.length() <= MAX_DESCRIPTION) return text;
        String cut = text.substring(0, MAX_DESCRIPTION - 1) + "…";
        warn.accept(owner + ": description is " + text.length() + " characters, Discord allows " + MAX_DESCRIPTION
                + "; cut to \"" + cut + "\"");
        return cut;
    }
}
