package com.mcserver.discordbot.bridge;

import java.util.ArrayDeque;
import java.util.Deque;

/** Console lines that wait to be posted, and how they become messages. Bounded, so a flood cannot fill the memory. */
final class ConsoleBuffer {

    static final int MAX_WAITING = 2000;
    /** Room for the code block around it within Discord's 2000. */
    static final int MAX_MESSAGE = 1900;

    private final Deque<String> lines = new ArrayDeque<>();
    private int dropped;

    synchronized void add(String text) {
        for (String line : text.split("\\R")) {
            if (line.isBlank()) continue;
            // Three of these would end the code block.
            String safe = line.replace("```", "'''");
            for (int from = 0; from < safe.length(); from += MAX_MESSAGE) {
                if (lines.size() >= MAX_WAITING) {
                    lines.removeFirst();
                    dropped++;
                }
                lines.addLast(safe.substring(from, Math.min(safe.length(), from + MAX_MESSAGE)));
            }
        }
    }

    /** The next message, or null when nothing waits. */
    synchronized String take() {
        if (lines.isEmpty()) return null;
        StringBuilder out = new StringBuilder("```\n");
        if (dropped > 0) {
            out.append("(").append(dropped).append(" lines left out: too many at once)\n");
            dropped = 0;
        }
        while (!lines.isEmpty() && (out.length() == 4 || out.length() + lines.peekFirst().length() + 1 <= MAX_MESSAGE + 4)) {
            out.append(lines.removeFirst()).append('\n');
        }
        return out.append("```").toString();
    }

    synchronized void clear() {
        lines.clear();
        dropped = 0;
    }
}
