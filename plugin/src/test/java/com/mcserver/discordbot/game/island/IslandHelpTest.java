package com.mcserver.discordbot.game.island;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class IslandHelpTest {

    @Test
    void helpComesOnceInAWhile() {
        assertEquals(0, IslandRules.helpWait(0, 3600, 5000));
        assertEquals(3600, IslandRules.helpWait(5000, 3600, 5000));
        assertEquals(1, IslandRules.helpWait(5000, 3600, 8599));
        assertEquals(0, IslandRules.helpWait(5000, 3600, 8600));
        assertEquals(0, IslandRules.helpWait(9000, 3600, 5000)); // the clock was set back
    }

    @Test
    void mostOfTheGeneratorStaysCobblestone() {
        assertEquals("COAL_ORE", IslandRules.ore(0));
        assertEquals("EMERALD_ORE", IslandRules.ore(129));
        assertNull(IslandRules.ore(130));
        assertNull(IslandRules.ore(999));
    }
}
