package com.mcserver.discordbot.game.gui;

import java.util.ArrayList;
import java.util.List;

/** Breaks menu text into lore lines; pure, so it is unit tested without a server. */
public final class LoreWrap {

    private LoreWrap() { }

    /**
     * Lines of at most {@code width} characters (a single longer word keeps its own line). A leading {@code §x}
     * colour code is repeated on every line, because lore lines do not inherit colour.
     */
    public static List<String> wrap(String original, int width) {
        String text = MenuManager.tr(original); // before it is cut into lines
        String colour = text.length() >= 2 && text.charAt(0) == '\u00a7' ? text.substring(0, 2) : "";
        String body = colour.isEmpty() ? text : text.substring(2);
        List<String> out = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : body.split(" ")) {
            if (word.isEmpty()) continue;
            if (line.length() > 0 && line.length() + 1 + word.length() > width) {
                out.add(colour + line);
                line.setLength(0);
            }
            if (line.length() > 0) line.append(' ');
            line.append(word);
        }
        if (line.length() > 0) out.add(colour + line);
        return out;
    }
}
