package com.mcserver.discordbot.game.troll;

import java.util.List;
import java.util.Locale;

/** Short tunes on note blocks for {@code /troll <player> song}, all of them old enough to belong to everyone. */
public enum Tune {

    /** Beethoven, Ode to Joy. */
    ODE("10 10 11 13 13 11 10 8 6 6 8 10 10:9 8:3 8:12"),
    /** Twinkle, Twinkle, Little Star. */
    TWINKLE("6 6 13 13 15 15 13:12 11 11 10 10 8 8 6:12"),
    /** Happy Birthday to You. */
    BIRTHDAY("13:4 13:2 15 13 18 17:12 13:4 13:2 15 13 20 18:12");

    /** How long a note lasts when the tune does not say. */
    private static final int TICKS = 6;

    /** @param step semitones above the lowest note of a note block (0 to 24) @param ticks until the next note */
    public record Note(int step, int ticks) {
        public float pitch() {
            return (float) Math.pow(2, (step - 12) / 12.0);
        }
    }

    private final List<Note> notes;

    Tune(String written) {
        this.notes = List.of(written.split(" ")).stream().map(word -> {
            String[] parts = word.split(":");
            return new Note(Integer.parseInt(parts[0]), parts.length > 1 ? Integer.parseInt(parts[1]) : TICKS);
        }).toList();
    }

    public List<Note> notes() {
        return notes;
    }

    public String word() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Tune find(String word) {
        for (Tune t : values()) if (t.word().equalsIgnoreCase(word)) return t;
        return null;
    }
}
