package com.mcserver.discordbot.game.oneblock;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

class PhasesTest {

    @Test
    void phasesCanBeShorterOrLonger() {
        Phases.Phase second = Phases.ALL.get(1);
        for (int percent : new int[] {10, 33, 50, 100, 170, 1000}) {
            int from = Phases.breaks(second, percent);
            assertSame(second, Phases.at(Phases.scaled(from, percent)), percent + "%");
            assertSame(Phases.ALL.get(0), Phases.at(Phases.scaled(from - 1, percent)), percent + "%");
        }
        assertEquals(100, Phases.breaks(second, 100));
        assertEquals(200, Phases.breaks(second, 200));
    }
}
