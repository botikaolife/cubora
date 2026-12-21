package com.mcserver.discordbot.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class CountdownMathTest {

    @Test
    void formatsDurations() {
        assertEquals("0s", CountdownMath.format(0));
        assertEquals("45s", CountdownMath.format(45));
        assertEquals("1m 30s", CountdownMath.format(90));
        assertEquals("2m", CountdownMath.format(120));
        assertEquals("1h 1m", CountdownMath.format(3700));
        assertEquals("0s", CountdownMath.format(-5));
    }

    @Test
    void announcesOnMinutesAndFinalSeconds() {
        assertTrue(CountdownMath.shouldAnnounce(300));
        assertTrue(CountdownMath.shouldAnnounce(60));
        assertFalse(CountdownMath.shouldAnnounce(90));
        assertTrue(CountdownMath.shouldAnnounce(30));
        assertTrue(CountdownMath.shouldAnnounce(1));
        assertFalse(CountdownMath.shouldAnnounce(45));
        assertFalse(CountdownMath.shouldAnnounce(0));
    }
}
