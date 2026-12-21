package com.mcserver.discordbot.game.announce;

import java.util.List;

/** Plain text lines about the announcements for a staff command; colour and prefix are added later by {@code Msg}. */
public final class AnnounceView {

    private AnnounceView() { }

    /** One message in a list: its number, who sees it and the template text (cut so a line stays short). */
    public static String line(int number, Announcement a) {
        String text = a.text().length() > 60 ? a.text().substring(0, 57).stripTrailing() + "..." : a.text();
        StringBuilder sb = new StringBuilder("#").append(number).append(' ').append(text);
        if (a.permission() != null) sb.append(" [needs ").append(a.permission()).append(']');
        if (!a.worlds().isEmpty()) sb.append(" [worlds: ").append(String.join(", ", a.worlds().stream().sorted().toList())).append(']');
        return sb.toString();
    }

    /** The status line: how many messages, how often and in which order. */
    public static String status(int messages, int intervalSeconds, AnnounceMode mode) {
        if (messages == 0) return "No announcements are set. Add messages under gameplay.announcements.messages in config.yml.";
        return messages + (messages == 1 ? " announcement" : " announcements") + ", one every "
                + duration(intervalSeconds) + ", in " + mode.label() + " order.";
    }

    /** Whole seconds as "45 seconds", "5 minutes", "1 hour 30 minutes". */
    public static String duration(int seconds) {
        if (seconds < 60) return seconds + (seconds == 1 ? " second" : " seconds");
        int minutes = seconds / 60;
        int rest = seconds % 60;
        if (minutes < 60) {
            String m = minutes + (minutes == 1 ? " minute" : " minutes");
            return rest == 0 ? m : m + " " + rest + (rest == 1 ? " second" : " seconds");
        }
        int hours = minutes / 60;
        int mins = minutes % 60;
        String h = hours + (hours == 1 ? " hour" : " hours");
        return mins == 0 ? h : h + " " + mins + (mins == 1 ? " minute" : " minutes");
    }

    /** The problems read from the config, ready to print one per line; empty when there are none. */
    public static List<String> problemLines(List<String> problems) {
        return problems.stream().map(p -> "Announcements: " + p).toList();
    }

    /** A mode word that is neither {@code order} nor {@code random}; the server reads it as order. */
    public static String unknownMode(String word) {
        return "mode \"" + word + "\" is not order or random, so order is used.";
    }

    /** An interval outside 30 seconds to one day; the nearest allowed value is used. */
    public static String intervalOutOfRange(long configured, int used) {
        return "interval-seconds " + configured + " is outside " + AnnounceRules.MIN_INTERVAL_SECONDS + " to "
                + AnnounceRules.MAX_INTERVAL_SECONDS + ", so " + used + " is used.";
    }

    /** The line that says how many more problems there are than were shown. */
    public static String moreProblems(int hidden) {
        return "...and " + hidden + " more. See the console.";
    }

    /** The line that says how many more messages there are than were listed. */
    public static String moreMessages(int hidden) {
        return "...and " + hidden + (hidden == 1 ? " more message" : " more messages") + " in config.yml.";
    }
}
