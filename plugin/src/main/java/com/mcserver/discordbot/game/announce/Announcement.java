package com.mcserver.discordbot.game.announce;

import java.util.Set;

/**
 * One announcement: the text as the admin wrote it (with {@code &} colour codes and {@code %placeholders%} still in
 * it), an optional permission a player needs to see it and an optional set of worlds it is limited to.
 *
 * @param text       the cleaned template, never blank, at most {@link AnnounceRules#MAX_TEXT} characters
 * @param permission a lower case permission node, or null when everyone may see it
 * @param worlds     lower case world names; empty means every world
 */
public record Announcement(String text, String permission, Set<String> worlds) {

    public Announcement {
        if (text == null || text.isBlank()) throw new IllegalArgumentException("An announcement needs text.");
        if (text.length() > AnnounceRules.MAX_TEXT) {
            throw new IllegalArgumentException("An announcement is at most " + AnnounceRules.MAX_TEXT + " characters.");
        }
        if (permission != null && permission.isBlank()) {
            throw new IllegalArgumentException("A blank permission would show the message to everyone: use null.");
        }
        worlds = worlds == null ? Set.of() : Set.copyOf(worlds);
    }

    /** An announcement for everyone in every world. */
    public static Announcement of(String text) {
        return new Announcement(text, null, Set.of());
    }
}
