package com.mcserver.discordbot.game.ops;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Notices when several people send the same message shortly after each other, the way groups of bots do. Works for
 * Minecraft and Discord; time is passed in. Only the last few hundred messages are remembered, scrambled and in memory.
 */
public final class WaveDetector {

    /** Shorter messages are things like "hello" and "good game", which many people really say at once. */
    static final int MIN_LETTERS = 16;
    private static final int KEEP = 500;

    private record Said(long at, int text, String who) { }

    private final Deque<Said> said = new ArrayDeque<>();

    /**
     * @param link whether there is a link in it; those count at any length
     * @return how many different people sent it within the time, this one included; 0 when it is too short to say
     */
    public synchronized int see(String text, boolean link, String who, long now, long seconds) {
        // Bots change spaces, signs and numbers so that no two messages are quite the same.
        String core = text.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}]", "");
        if (core.length() < (link ? 4 : MIN_LETTERS)) return 0;
        while (!said.isEmpty() && (said.peekFirst().at() < now - seconds || said.size() >= KEEP)) said.pollFirst();
        said.addLast(new Said(now, core.hashCode(), who));
        Set<String> people = new HashSet<>();
        for (Said s : said) if (s.text() == core.hashCode()) people.add(s.who());
        return people.size();
    }

    public synchronized void clear() {
        said.clear();
    }
}
