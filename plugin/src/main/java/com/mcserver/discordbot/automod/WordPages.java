package com.mcserver.discordbot.automod;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/** Splits the banned list into pages that each fit in one Discord message. */
final class WordPages {

    static final int PAGE_LENGTH = 1800;

    private WordPages() { }

    static List<String> of(Collection<String> words) {
        List<String> pages = new ArrayList<>();
        StringBuilder page = new StringBuilder();
        for (String word : words) {
            String entry = "`" + word + "`";
            if (page.length() > 0 && page.length() + 2 + entry.length() > PAGE_LENGTH) {
                pages.add(page.toString());
                page.setLength(0);
            }
            if (page.length() > 0) page.append(", ");
            page.append(entry);
        }
        if (page.length() > 0) pages.add(page.toString());
        return pages;
    }
}
