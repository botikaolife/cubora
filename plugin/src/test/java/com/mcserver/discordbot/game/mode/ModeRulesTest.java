package com.mcserver.discordbot.game.mode;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mcserver.discordbot.game.SavedLocation;
import com.mcserver.discordbot.game.util.Confirm;
import com.mcserver.discordbot.game.util.Invites;
import com.mcserver.discordbot.game.util.Places;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Material;
import org.junit.jupiter.api.Test;

class ModeRulesTest {

    @Test
    void plotsAndRoadsAlternateOnBothSidesOfZero() {
        assertEquals(new Grid.Cell(0, 0), Grid.plotAt(0, 31, 32, 7));
        assertNull(Grid.plotAt(32, 0, 32, 7));
        assertEquals(new Grid.Cell(1, 0), Grid.plotAt(39, 0, 32, 7));
        assertNull(Grid.plotAt(-1, 0, 32, 7));
        assertEquals(new Grid.Cell(-1, -1), Grid.plotAt(-8, -39, 32, 7));
    }

    @Test
    void theSpiralVisitsEveryCellOnceNearestRingsFirst() {
        Set<Grid.Cell> seen = new HashSet<>();
        int ring = 0;
        for (int n = 0; n < 21 * 21; n++) {
            Grid.Cell c = Grid.spiral(n);
            assertTrue(seen.add(c), "cell " + n + " twice");
            int at = Math.max(Math.abs(c.x()), Math.abs(c.z()));
            assertTrue(at >= ring && at <= 10, n + " -> " + c);
            ring = at;
        }
    }

    @Test
    void theAreaAroundAnIslandHasExactlyItsSizeAndStaysInItsCell() {
        int n = 0;
        for (int x = -300; x < 300; x++) if (Grid.within(x, 0, 0, 0, 100)) n++;
        assertEquals(100, n);
        for (int edge : new int[] {-200, 199}) {
            assertTrue(Grid.within(512 + edge, 0, 512, 0, 400));
            assertEquals(new Grid.Cell(1, 0), Grid.islandCell(512 + edge, 0));
        }
    }

    @Test
    void thePlotWorldIsRebuiltAsItWasGenerated() {
        assertEquals(Material.GRASS_BLOCK, ModeWorlds.original(0, ModeWorlds.GROUND, 0, 32, 7));
        assertEquals(Material.SMOOTH_STONE, ModeWorlds.original(33, ModeWorlds.GROUND, 0, 32, 7));
        assertEquals(Material.AIR, ModeWorlds.original(0, ModeWorlds.GROUND + 1, 0, 32, 7));
        assertTrue(ModeWorlds.reserved("minecord_plots"));
        assertFalse(ModeWorlds.reserved("world"));
    }

    @Test
    void worldListsTakeNamesAndAStar() {
        assertTrue(WorldList.contains("world, world_nether", "World_Nether"));
        assertTrue(WorldList.contains("*", "anything"));
        assertFalse(WorldList.contains("world_nether", "world"));
        assertFalse(WorldList.contains("", "world"));
        assertFalse(WorldList.contains(" , ", ""));
    }

    @Test
    void aConfirmationIsForOneActionOnceAndExpires() {
        long[] now = {0};
        Confirm c = new Confirm(() -> now[0]);
        assertFalse(c.check("a", "delete x"));
        assertFalse(c.check("a", "delete y"), "another action starts over");
        assertFalse(c.check("b", "delete y"), "another person");
        assertTrue(c.check("a", "delete y"));
        assertFalse(c.check("a", "delete y"), "used up");
        now[0] = Confirm.MILLIS + 1;
        assertFalse(c.check("a", "delete y"), "too late");
    }

    @Test
    void anInvitationIsForOneGroupOnceAndExpires() {
        long[] now = {0};
        Invites i = new Invites(() -> now[0]);
        UUID p = UUID.randomUUID();
        assertTrue(i.add(p, 1));
        assertFalse(i.add(p, 1), "no repeats while it is open");
        assertFalse(i.take(p, 2));
        assertTrue(i.take(p, 1));
        assertFalse(i.take(p, 1));
        i.add(p, 1);
        now[0] = Invites.MILLIS + 1;
        assertFalse(i.take(p, 1));
        assertTrue(i.add(p, 1), "a new one after it expired");
    }

    @Test
    void placesSurviveAsText() {
        SavedLocation at = new SavedLocation("my; world", -1.5, 64, 2.25, 90, -10);
        assertEquals(at, Places.read(Places.write(at)));
        assertNull(Places.read(""));
        assertNull(Places.read("1;2;x;0;0;w"));
    }
}
