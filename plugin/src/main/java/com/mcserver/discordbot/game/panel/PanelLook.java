package com.mcserver.discordbot.game.panel;

import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reads what the owner wrote for the panel: its colour and the lines of their own. Pure. */
final class PanelLook {

    /** What can stand in {@code {}} in a line of one's own. */
    static final Set<String> WORDS = Set.of("player", "rank", "money", "world", "online", "ping", "kills", "deaths", "playtime");
    private static final int MOST = 5;
    private static final int LONGEST = 40;
    private static final Pattern WORD = Pattern.compile("\\{([a-z]+)}");

    private PanelLook() { }

    /** A name such as {@code gold} or a number such as {@code #ffaa00}; gold for anything else. */
    static TextColor colour(String text) {
        String name = text.strip().toLowerCase(Locale.ROOT).replace(' ', '_');
        TextColor colour = name.startsWith("#") ? TextColor.fromHexString(name) : NamedTextColor.NAMES.value(name);
        return colour == null ? NamedTextColor.GOLD : colour;
    }

    /**
     * The owner's lines, with {@code |} between them, & colours and words in braces. A line whose words all have
     * nothing to say here, such as money in the lobby, is left away.
     *
     * @param fact what stands for a word; null for one that does not exist
     */
    static List<String> own(String text, UnaryOperator<String> fact) {
        List<String> out = new ArrayList<>();
        if (text.isBlank()) return out;
        for (String line : text.split("\\|")) {
            if (out.size() == MOST) break;
            boolean asked = false;
            boolean answered = false;
            StringBuilder done = new StringBuilder();
            Matcher m = WORD.matcher(line.strip().replaceAll("&([0-9a-fk-orA-FK-OR])", "\u00a7$1"));
            while (m.find()) {
                String value = fact.apply(m.group(1));
                if (value == null) continue; // stays as it is written
                asked = true;
                answered |= !value.isEmpty();
                m.appendReplacement(done, Matcher.quoteReplacement(value));
            }
            m.appendTail(done);
            if (!asked || answered) out.add(done.length() > LONGEST ? done.substring(0, LONGEST) : done.toString());
        }
        return out;
    }
}
