package com.mcserver.discordbot.game.log;

import com.mcserver.discordbot.game.util.Durations;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/** The text of the activity log as plain lines (no colour codes, no Bukkit types) so it is unit tested. */
public final class LogView {

    /** Rows of activity shown before "... and N more". */
    public static final int ROWS = 15;

    private LogView() { }

    /** "just now" under a minute, else "2h 5m ago". A time in the future (clock moved back) reads as just now. */
    public static String ago(long createdAt, long now) {
        long delta = now - createdAt;
        if (delta < 60) return "just now";
        return Durations.format(delta) + " ago";
    }

    /** One row: "[2h 5m ago] Steve joined" and, when the event has a place, " (world 10 64 -20)". */
    public static String line(LogEntry e, long now) {
        String what = switch (e.kind()) {
            case JOIN -> e.playerName() + " joined";
            case QUIT -> e.playerName() + " left";
            // A death without a server message is stored as "died" (LogRules.DIED), which alone would not name the player.
            case DEATH -> e.detail().isEmpty() || e.detail().equals(LogRules.DIED) ? e.playerName() + " " + LogRules.DIED : e.detail();
            case COMMAND -> e.playerName() + " ran " + (e.detail().isEmpty() ? "a command" : e.detail());
        };
        String place = e.hasPlace() ? " (" + e.world() + " " + e.x() + " " + e.y() + " " + e.z() + ")" : "";
        return "[" + ago(e.createdAt(), now) + "] " + what + place;
    }

    /** What is said when a player has no rows. */
    public static String empty(String playerName) {
        return "No activity on record for " + playerName + ".";
    }

    /**
     * The history of one player, newest first: a heading, up to {@link #ROWS} rows and "... and N more" when
     * {@code total} (all rows the player has) is bigger than the rows shown. The input need not be sorted.
     */
    public static List<String> history(String playerName, List<LogEntry> entries, long total, long now) {
        if (entries.isEmpty()) return List.of(empty(playerName));
        List<LogEntry> newest = entries.stream()
                .sorted(Comparator.comparingLong(LogEntry::createdAt).thenComparingLong(LogEntry::id).reversed())
                .limit(ROWS)
                .toList();
        List<String> lines = new ArrayList<>();
        lines.add("Activity for " + playerName + " (newest first):");
        for (LogEntry e : newest) lines.add(line(e, now));
        long more = total - newest.size();
        if (more > 0) lines.add("... and " + more + " more");
        return lines;
    }

    /** The console warning for a word in {@code gameplay.activity.kinds} that is not a kind. */
    public static String unknownKindWarning(String word) {
        String valid = java.util.Arrays.stream(LogKind.values()).map(LogKind::label).collect(Collectors.joining(", "));
        return "gameplay.activity.kinds: \"" + word + "\" is not an activity kind and is ignored (use " + valid + ").";
    }

    /** What is being logged, for a status line: "Logging: join, quit, death" or "Logging: nothing". */
    public static String kindsLine(Set<LogKind> kinds, int retentionDays) {
        String names = kinds.isEmpty() ? "nothing" : kinds.stream()
                .sorted(Comparator.comparingInt(Enum::ordinal))
                .map(LogKind::label)
                .collect(Collectors.joining(", "));
        return "Logging: " + names + ". Kept for " + retentionDays + (retentionDays == 1 ? " day." : " days.");
    }
}
