package com.mcserver.discordbot.game.combat;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class OldCombatRulesTest {

    @Test
    void weaponsHitAsTheyDidBefore() {
        assertEquals(8.0, 7 * OldCombatRules.times("DIAMOND_SWORD"), 0.001);
        assertEquals(6.0, 9 * OldCombatRules.times("IRON_AXE"), 0.001);
        for (String same : new String[] {"AIR", "STICK", "DIAMOND_PICKAXE", "TRIDENT", "ODD_SWORD"}) assertEquals(1, OldCombatRules.times(same), same);
    }
}
