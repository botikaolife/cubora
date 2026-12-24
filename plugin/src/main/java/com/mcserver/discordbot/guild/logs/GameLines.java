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
            "register", "reg", "changepassword", "changepass", "link", "report", "appeal", "staffchat", "sc", "clanchat", "cc",
            "partychat", "pc", "gc", "groupchat", "f", "faction", "clan", "party", "p", "friend");

    private GameLines() { }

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
        List<String> out = new ArrayList<>();
        StringBuilder page = new StringBuilder();
        for (String line : lines) {
            String cut = line.length() > MAX_MESSAGE ? line.substring(0, MAX_MESSAGE) : line;
            if (page.length() > 0 && page.length() + 1 + cut.length() > MAX_MESSAGE) {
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
