package com.mcserver.discordbot.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class LevelMathTest {

    @Test
    void zeroXpIsLevelZero() {
        assertEquals(0, LevelingStore.levelFromXp(0));
    }

    @Test
    void levelBoundariesAreConsistent() {
        for (int level = 1; level <= 50; level++) {
            long needed = LevelingStore.totalXpForLevel(level);
            assertEquals(level, LevelingStore.levelFromXp(needed), "exactly at threshold for level " + level);
            assertEquals(level - 1, LevelingStore.levelFromXp(needed - 1), "one XP short of level " + level);
        }
    }

    @Test
    void thresholdsIncrease() {
        for (int level = 1; level < 50; level++) {
            assertTrue(LevelingStore.totalXpForLevel(level + 1) > LevelingStore.totalXpForLevel(level));
        }
    }

    @Test
    void formatsDurations() {
        assertEquals("5s", TimeUtil.formatDuration(Duration.ofSeconds(5)));
        assertEquals("2m 3s", TimeUtil.formatDuration(Duration.ofSeconds(123)));
        assertEquals("1d 1h 1m 1s", TimeUtil.formatDuration(Duration.ofSeconds(86400 + 3600 + 60 + 1)));
    }

    @Test
    void joinsArgsFromIndex() {
        assertEquals("b c", ArgsUtil.joinFrom(new String[] {"a", "b", "c"}, 1));
        assertEquals("", ArgsUtil.joinFrom(new String[] {"a"}, 1));
    }
}
