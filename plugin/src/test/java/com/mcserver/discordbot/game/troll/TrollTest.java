package com.mcserver.discordbot.game.troll;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TrollTest {

    @Test
    void everyNoteIsOneANoteBlockCanPlay() {
        for (Tune tune : Tune.values()) {
            for (Tune.Note note : tune.notes()) {
                assertTrue(note.step() >= 0 && note.step() <= 24 && note.ticks() > 0, tune + " " + note);
                assertTrue(note.pitch() >= 0.5f && note.pitch() <= 2f, tune + " " + note);
            }
        }
    }

    @Test
    void pranksAreFoundByTheirWord() {
        for (Prank prank : Prank.values()) assertEquals(prank, Prank.find(prank.word().toUpperCase(java.util.Locale.ROOT)));
    }
}
