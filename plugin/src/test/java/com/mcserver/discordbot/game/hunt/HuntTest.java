package com.mcserver.discordbot.game.hunt;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class HuntTest {

    private static final UUID A = new UUID(0, 1);
    private static final UUID B = new UUID(0, 2);
    private static final UUID C = new UUID(0, 3);

    @Test
    void drawsAtLeastOneOfEach() {
        List<UUID> all = List.of(A, B, C);
        for (int i = 0; i < 20; i++) {
            assertEquals(1, Hunt.draw(all, 0, new Random(i)).size());
            assertEquals(2, Hunt.draw(all, 9, new Random(i)).size());
            assertTrue(new Hunt(Hunt.draw(all, 9, new Random(i)), all).possible());
        }
        assertFalse(new Hunt(all, all).possible());
    }

    @Test
    void huntersWinWhenTheLastRunnerIsCaught() {
        Hunt h = new Hunt(List.of(A, B), List.of(A, B, C));
        assertFalse(h.hunts(A));
        assertTrue(h.caught(A));
        assertFalse(h.caught(A), "only once");
        assertFalse(h.caught(C), "a hunter is not caught");
        assertFalse(h.huntersWon());
        assertTrue(h.isOut(A));
        assertTrue(h.caught(B));
        assertTrue(h.huntersWon());
    }

    @Test
    void whoComesLateHuntsAndWhoWasCaughtStaysOut() {
        Hunt h = new Hunt(List.of(A), List.of(B));
        assertTrue(h.joinLate(C));
        assertTrue(h.hunts(C));
        assertFalse(h.joinLate(B));
        h.caught(A);
        assertFalse(h.joinLate(A));
    }

    @Test
    void aRunnerMayComeBackInTime() {
        Hunt h = new Hunt(List.of(A), List.of(B));
        assertFalse(h.goneTooLong(A, true, 0, 60));
        assertFalse(h.goneTooLong(A, false, 10, 60));
        assertFalse(h.goneTooLong(A, false, 69, 60));
        assertFalse(h.goneTooLong(A, true, 70, 60));
        assertFalse(h.goneTooLong(A, false, 100, 60), "the time starts again");
        assertTrue(h.goneTooLong(A, false, 160, 60));
    }

    @Test
    void leavingTakesSomeoneOut() {
        Hunt h = new Hunt(List.of(A), List.of(B));
        h.remove(B);
        assertFalse(h.plays(B));
        assertFalse(h.possible());
    }
}
