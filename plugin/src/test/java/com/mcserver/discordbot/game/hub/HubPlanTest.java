package com.mcserver.discordbot.game.hub;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class HubPlanTest {

    private final HubPlan plan = HubPlan.get();

    @Test
    void staysInsideItsBoxAndUsesOnlyNamesThatNeverChanged() {
        for (HubPlan.Spot s : plan.spots()) {
            assertTrue(s.x() >= HubPlan.MIN_X && s.x() <= HubPlan.MAX_X && s.y() >= HubPlan.MIN_Y && s.y() <= HubPlan.MAX_Y && s.z() >= HubPlan.MIN_Z && s.z() <= HubPlan.MAX_Z, s.toString());
            // Renamed in 1.20.3 and 1.21.9.
            assertFalse(Set.of("grass", "short_grass", "chain", "iron_chain").contains(s.block().replaceAll("\\[.*", "")), s.toString());
        }
        assertTrue(plan.spots().size() < 200_000);
    }

    @Test
    void everyFigureHasAPlaceWithRoomAndAFloor() {
        assertEquals(12, plan.pads().size());
        Set<String> places = new HashSet<>();
        Set<String> colours = new HashSet<>();
        for (HubPlan.Pad p : plan.pads()) {
            int x = (int) Math.floor(p.x());
            int z = (int) Math.floor(p.z());
            assertEquals("smooth_quartz_slab", plan.at(x, HubPlan.GROUND + 1, z));
            for (int y = HubPlan.GROUND + 2; y <= HubPlan.GROUND + 5; y++) assertNull(plan.at(x, y, z), p.toString());
            assertTrue(places.add(x + " " + z));
            assertTrue(colours.add(p.colour()));
        }
    }

    @Test
    void playersCanWalkFromTheSpawnToTheParkour() {
        // Around the fountain, through the gate and over the bridge.
        for (int z = 15; z >= HubPlan.PARKOUR_Z + 1; z--) {
            int x = z <= 7 && z >= -7 ? 6 : 1;
            assertNotNull(plan.at(x, HubPlan.GROUND, z), "floor at " + z);
            if (z > HubPlan.PARKOUR_Z + 8) for (int y = 1; y <= 2; y++) assertNull(plan.at(x, HubPlan.GROUND + y, z), "room at " + z);
        }
        assertEquals("light_weighted_pressure_plate", plan.at(0, HubPlan.GROUND + 1, HubPlan.PARKOUR_Z));
    }

    @Test
    void theParkourFieldIsEmpty() {
        for (HubPlan.Spot s : plan.spots()) {
            boolean inField = Math.hypot(s.x(), s.z() - HubPlan.PARKOUR_Z) <= JumpCourse.RADIUS + 1 && s.y() >= HubPlan.GROUND + 1 + JumpCourse.LOW;
            assertFalse(inField, s.toString());
        }
    }
}
