package com.mcserver.discordbot.game.gui;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * The pages a player has opened, newest first. {@link #back()} returns to the previous one.
 * Depth is capped so a player cannot grow it without bound; the oldest page is dropped first.
 */
public final class NavStack<T> {

    public static final int MAX_DEPTH = 16;

    private final Deque<T> items = new ArrayDeque<>();

    /** Forgets everything and makes {@code root} the only page. */
    public void reset(T root) {
        items.clear();
        items.addFirst(root);
    }

    public void push(T page) {
        items.addFirst(page);
        while (items.size() > MAX_DEPTH) items.removeLast();
    }

    /** The page being shown, or null when empty. */
    public T current() {
        return items.peekFirst();
    }

    public boolean canGoBack() {
        return items.size() > 1;
    }

    /** Drops the current page and returns the one before it, or null (and changes nothing) at the root. */
    public T back() {
        if (!canGoBack()) return null;
        items.removeFirst();
        return items.peekFirst();
    }

    public int depth() {
        return items.size();
    }

    public boolean isEmpty() {
        return items.isEmpty();
    }
}
