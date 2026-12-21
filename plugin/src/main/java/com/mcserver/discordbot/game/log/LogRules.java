package com.mcserver.discordbot.game.log;

import com.mcserver.discordbot.game.mod.ModRules;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** The rules of the activity log as pure functions, so they can be unit tested without a server. */
public final class LogRules {

    public static final int MAX_DETAIL = 200;
    public static final int DEFAULT_RETENTION_DAYS = 30;
    public static final int MIN_RETENTION_DAYS = 1;
    /** How often old rows are removed while the log is on, besides once when it starts. */
    public static final int PRUNE_INTERVAL_HOURS = 6;
    /** What a death row stores when the server gave no death message. */
    public static final String DIED = "died";
    public static final int MAX_RETENTION_DAYS = 3650;

    /** Commands whose arguments are never stored: private messages and the usual login commands. */
    public static final List<String> DEFAULT_PRIVATE_COMMANDS = List.of(
            "msg", "tell", "w", "whisper", "r", "reply", "me", "teammsg", "tm", "mail", "pm", "t",
            "login", "l", "register", "reg", "unregister", "changepassword", "passwd", "password");

    private LogRules() { }

    /** The kinds named in a config list, plus the words that are not a kind (so the console can name them). */
    public record Kinds(Set<LogKind> kinds, List<String> unknown) { }

    /** The kinds logged when the config does not say. */
    public static Set<LogKind> defaultKinds() {
        Set<LogKind> out = EnumSet.noneOf(LogKind.class);
        for (LogKind kind : LogKind.values()) {
            if (kind.defaultOn()) out.add(kind);
        }
        return out;
    }

    /**
     * Reads the configured kind list. A missing list (null) means the defaults; an empty list is kept and means
     * nothing is logged; an unknown word is skipped and reported, the others still count.
     */
    public static Kinds parseKinds(Collection<String> configured) {
        if (configured == null) return new Kinds(defaultKinds(), List.of());
        Set<LogKind> kinds = EnumSet.noneOf(LogKind.class);
        List<String> unknown = new ArrayList<>();
        for (String word : configured) {
            LogKind.byLabel(word).ifPresentOrElse(kinds::add, () -> unknown.add(word == null ? "null" : word.trim()));
        }
        return new Kinds(kinds, unknown);
    }

    /**
     * Cleans text for a log row: colour codes ({@code §c}) and control characters removed, white space collapsed, and
     * a long text is cut to {@link #MAX_DETAIL} characters ending in "...". Unlike a punishment reason, a log text is
     * cut and never refused, because losing the whole event is worse than losing the end of its text.
     */
    public static String cleanDetail(String raw) {
        if (raw == null) return "";
        String s = raw.replaceAll("(?i)§[0-9a-fk-orx]", "").replace("§", "");
        s = s.replaceAll("\\p{Cntrl}", " ").replaceAll("\\s+", " ").strip();
        if (s.length() > MAX_DETAIL) s = s.substring(0, MAX_DETAIL - 3).stripTrailing() + "...";
        return s;
    }

    /**
     * What is stored for a typed command: the line with one leading slash, cleaned and cut. When the command is one
     * of {@code privateCommands} the arguments are replaced by {@code <hidden>} (a bare command has none to hide).
     * Empty when the line holds no command name.
     */
    public static String commandDetail(String line, Collection<String> privateCommands) {
        String label = ModRules.commandLabel(line);
        if (label.isEmpty()) return "";
        String text = line.strip();
        while (text.startsWith("/")) text = text.substring(1).stripLeading();
        boolean hasArgs = text.indexOf(' ') >= 0;
        if (hasArgs && ModRules.listed(line, privateCommands)) {
            return cleanDetail("/" + text.substring(0, text.indexOf(' ')) + " <hidden>");
        }
        return cleanDetail("/" + text);
    }

    /** The text of a death: the cleaned death message, or "died" when the server gave none. */
    public static String deathDetail(String message) {
        String clean = cleanDetail(message);
        return clean.isEmpty() ? DIED : clean;
    }

    /** True when an event of this kind is written. */
    public static boolean shouldRecord(LogKind kind, Set<LogKind> enabled) {
        return kind != null && enabled != null && enabled.contains(kind);
    }

    /** Retention in days, kept inside 1 to 3650 so a typo can neither keep nothing nor fill the disk forever. */
    public static int retentionDays(long configured) {
        return (int) Math.max(MIN_RETENTION_DAYS, Math.min(MAX_RETENTION_DAYS, configured));
    }

    /** Rows created before this epoch second are old enough to be removed. Never below 0. */
    public static long cutoff(long nowSeconds, long configuredDays) {
        return Math.max(0, nowSeconds - retentionDays(configuredDays) * 86_400L);
    }

    /** Lower case label, for tests and messages that name a kind. */
    public static String kindWord(LogKind kind) {
        return kind.label().toLowerCase(Locale.ROOT);
    }
}
