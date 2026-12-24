package com.mcserver.discordbot.game.sheep;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class FlockTest {

    private final List<UUID> three = List.of(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());

    @Test
    void thereIsAlwaysSomeoneToHideAndSomeoneToLook() {
        assertEquals(1, new Flock(three, 0, 5, new Random(1)).seekers().size());
        assertEquals(1, new Flock(three, 9, 5, new Random(1)).sheep().size());
        assertThrows(IllegalArgumentException.class, () -> new Flock(three.subList(0, 1), 1, 5, new Random(1)));
    }

    @Test
    void theSeekerWinsByFindingAllAndLosesByGuessingWrong() {
        Flock found = new Flock(three, 1, 2, new Random(2));
        assertEquals(Flock.End.RUNNING, found.end());
        found.sheep().forEach(found::out);
        assertEquals(Flock.End.SEEKERS_WIN, found.end());

        Flock missed = new Flock(three, 1, 2, new Random(3));
        UUID seeker = missed.seekers().iterator().next();
        assertEquals(1, missed.missed(seeker));
        assertEquals(0, missed.missed(seeker));
        assertEquals(Flock.End.SHEEP_WIN, missed.end());
    }
}
