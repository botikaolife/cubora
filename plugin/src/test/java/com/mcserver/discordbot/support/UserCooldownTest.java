package com.mcserver.discordbot.support;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class UserCooldownTest {

    @Test
    void firstUseIsFreeThenItWaitsTheWholeSeconds() {
        UserCooldown c = new UserCooldown();
        assertEquals(0, c.tryUse("a", 1_000, 60));
        assertEquals(60, c.tryUse("a", 1_000, 60));
        assertEquals(30, c.tryUse("a", 31_000, 60));
        assertEquals(1, c.tryUse("a", 60_500, 60), "a started second rounds up to 1, never 0");
    }

    @Test
    void aPartialSecondRoundsUpSoTheMemberIsNeverToldToRetryTooEarly() {
        UserCooldown c = new UserCooldown();
        c.tryUse("a", 0, 10);
        assertEquals(2, c.tryUse("a", 8_500, 10), "1.5 s left is 2, not 1");
        assertEquals(1, c.tryUse("a", 9_001, 10));
    }

    @Test
    void itOpensExactlyWhenTheTimeIsUp() {
        UserCooldown c = new UserCooldown();
        c.tryUse("a", 0, 10);
        assertEquals(1, c.tryUse("a", 9_999, 10));
        assertEquals(0, c.tryUse("a", 10_000, 10));
    }

    @Test
    void keysAreIndependent() {
        UserCooldown c = new UserCooldown();
        assertEquals(0, c.tryUse("a", 0, 60));
        assertEquals(0, c.tryUse("b", 0, 60));
        assertTrue(c.tryUse("a", 1, 60) > 0);
    }

    @Test
    void zeroSecondsMeansNoCooldownAndRecordsNothing() {
        UserCooldown c = new UserCooldown();
        assertEquals(0, c.tryUse("a", 0, 0));
        assertEquals(0, c.tryUse("a", 0, 0));
        assertEquals(0, c.size());
    }

    @Test
    void aRefusedTryDoesNotExtendTheWait() {
        UserCooldown c = new UserCooldown();
        c.tryUse("a", 0, 10);
        c.tryUse("a", 5_000, 10);
        assertEquals(0, c.tryUse("a", 10_000, 10));
    }

    @Test
    void forgetGivesTheTurnBack() {
        UserCooldown c = new UserCooldown();
        c.tryUse("a", 0, 60);
        c.forget("a");
        assertEquals(0, c.tryUse("a", 1, 60));
    }

    @Test
    void expiredEntriesArePrunedSoMemoryStaysBounded() {
        UserCooldown c = new UserCooldown();
        for (int i = 0; i < 1000; i++) c.tryUse("u" + i, 0, 1);
        assertEquals(1000, c.size());
        c.tryUse("late", 5_000, 1);
        assertEquals(1, c.size());
    }

    @Test
    void configuredSecondsAreKeptInRange() {
        assertEquals(60, UserCooldown.seconds(null, 60));
        assertEquals(0, UserCooldown.seconds(-5, 60));
        assertEquals(3600, UserCooldown.seconds(99999, 60));
        assertEquals(45, UserCooldown.seconds(45, 60));
    }
}
