package com.mcserver.discordbot.game.unlock;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class UnlocksTest {

    @Test
    void onlyGearIsLocked() {
        assertEquals(Unlocks.Stage.DIAMOND, Unlocks.of("DIAMOND_PICKAXE"));
        assertEquals(Unlocks.Stage.NETHERITE, Unlocks.of("NETHERITE_BOOTS"));
        assertEquals(Unlocks.Stage.IRON, Unlocks.of("IRON_AXE"));
        assertEquals(Unlocks.Stage.ELYTRA, Unlocks.of("ELYTRA"));
        for (String free : new String[] {"DIAMOND", "IRON_INGOT", "DIAMOND_ORE", "IRON_DOOR", "GOLDEN_SWORD", "DIAMOND_HORSE_ARMOR", "NETHERITE_INGOT"}) assertNull(Unlocks.of(free), free);
    }

    @Test
    void daysBeginAtOneAndZeroNeverUnlocks() {
        assertEquals(1, Unlocks.day(-5, 100));
        assertEquals(1, Unlocks.day(99, 100));
        assertEquals(2, Unlocks.day(100, 100));
        assertTrue(Unlocks.open(1, 1));
        assertFalse(Unlocks.open(3, 2));
        assertTrue(Unlocks.open(3, 3));
        assertFalse(Unlocks.open(0, 1000));
        assertEquals(150, Unlocks.left(3, 50, 100));
        assertEquals(0, Unlocks.left(2, 500, 100));
    }
}
