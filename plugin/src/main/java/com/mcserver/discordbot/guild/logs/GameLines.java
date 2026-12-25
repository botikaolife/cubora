package com.mcserver.discordbot.guild.logs;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** What is kept out of the command log, and how many lines become a few messages. Pure. */
final class GameLines {

    static final int MAX_MESSAGE = 3800;

    /** What follows these commands is private or secret, so only the command itself is logged. */
    private static final Set<String> PRIVATE = Set.of("msg", "tell", "w", "whisper", "reply", "r", "me-private", "mail", "login", "l",
            "register", "reg", "password", "changepassword", "changepass", "link", "report", "appeal", "staffchat", "sc", "clanchat", "cc",
            "partychat", "pc", "gc", "groupchat", "f", "faction", "clan", "team", "party", "p", "friend");

    /** Commands that change who may do what, or that throw people out. */
    private static final Set<String> STAFF = Set.of("op", "deop", "ban", "ban-ip", "tempban", "pardon", "pardon-ip", "unban", "kick", "mute", "tempmute", "unmute",
            "whitelist", "gamemode", "gm", "stop", "restart", "reload", "groups", "lp", "luckperms");

    private GameLines() { }

    /** The name of a typed command when it belongs in the operators' log, else null. */
    static String staffCommand(String typed) {
        String name = typed.strip().replaceFirst("^/", "").split(" ", 2)[0].toLowerCase(Locale.ROOT);
        name = name.substring(name.lastIndexOf(':') + 1);
        return STAFF.contains(name) ? name : null;
    }

    /** {@code /op Alex} in words, or null when it is not one of op and deop with a name. */
    static String operatorChange(String typed, String by) {
        String[] parts = typed.strip().replaceFirst("^/", "").split("\\s+");
        String name = staffCommand(typed);
        if (parts.length < 2 || name == null) return null;
        return switch (name) {
            case "op" -> parts[1] + " was made operator by " + by;
            case "deop" -> parts[1] + " is no longer operator (by " + by + ")";
            default -> null;
        };
    }

    /** A typed command, with what must not be copied to Discord left out. */
    static String command(String typed) {
        String line = typed.strip();
        if (line.startsWith("/")) line = line.substring(1);
        int space = line.indexOf(' ');
        String name = (space < 0 ? line : line.substring(0, space)).toLowerCase(Locale.ROOT);
        name = name.substring(name.lastIndexOf(':') + 1);
        String shown = space < 0 ? line : PRIVATE.contains(name) ? line.substring(0, space) + " …" : line;
        return "/" + (shown.length() > 200 ? shown.substring(0, 200) + "…" : shown);
    }

    /** Lines joined into as few messages as fit, in order. */
    static List<String> pages(List<String> lines) {
        return pages(lines, MAX_MESSAGE);
    }

    static List<String> pages(List<String> lines, int max) {
        List<String> out = new ArrayList<>();
        StringBuilder page = new StringBuilder();
        for (String line : lines) {
            String cut = line.length() > max ? line.substring(0, max) : line;
            if (page.length() > 0 && page.length() + 1 + cut.length() > max) {
                out.add(page.toString());
                page.setLength(0);
            }
            if (page.length() > 0) page.append('\n');
            page.append(cut);
        }
        if (page.length() > 0) out.add(page.toString());
        return out;
    }
}
