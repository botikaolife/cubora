package com.mcserver.discordbot.modcmd;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the target of a ban from the arguments. Only the <b>first</b> word names the target (a mention
 * or a numeric id); before, a mention anywhere in the line won, so {@code !ban 1234... see @Alex}
 * banned Alex and not the id.
 */
public final class ModTarget {
    private static final Pattern MENTION = Pattern.compile("<@!?(\\d{15,20})>");
    private static final Pattern ID = Pattern.compile("\\d{15,20}");
    public static final int MAX_IDS = 25;

    private ModTarget() { }

    /** The user id named by the first word, or null when it is neither a mention nor an id. */
    public static String first(String[] args) {
        if (args == null || args.length == 0 || args[0] == null) return null;
        return idOf(args[0]);
    }

    static String idOf(String word) {
        Matcher m = MENTION.matcher(word);
        if (m.matches()) return m.group(1);
        return ID.matcher(word).matches() ? word : null;
    }

    /** The leading ids of a massban line, without repeats, and where the reason starts. */
    public record Ids(List<String> ids, int reasonStart, int repeats) { }

    public static Ids ids(String[] args) {
        Set<String> seen = new LinkedHashSet<>();
        int repeats = 0;
        int reasonStart = args.length;
        for (int i = 0; i < args.length; i++) {
            String id = idOf(args[i]);
            if (id == null) { reasonStart = i; break; }
            if (!seen.add(id)) repeats++;
        }
        return new Ids(new ArrayList<>(seen), reasonStart, repeats);
    }
}
