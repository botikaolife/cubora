package com.mcserver.discordbot.game.hub;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class HubPlanTest {

    private static final HubPlan PLAN = HubPlan.make();

    private interface Look {
        void at(int x, int y, int z, String block);
    }

    private static void all(Look look) {
        for (int y = HubPlan.MIN_Y; y <= HubPlan.MAX_Y; y++) {
            for (int z = HubPlan.MIN_Z; z <= HubPlan.MAX_Z; z++) {
                for (int x = HubPlan.MIN_X; x <= HubPlan.MAX_X; x++) if (PLAN.at(x, y, z) != null) look.at(x, y, z, PLAN.at(x, y, z));
            }
        }
    }

    private static boolean open(String block) {
        return block == null || List.of("fern", "tall_grass", "slab", "stairs", "poppy", "daisy", "dandelion", "bluet", "cornflower", "tulip", "allium").stream().anyMatch(block::contains);
    }

    @Test
    void usesOnlyNamesThatNeverChanged() {
        Set<String> names = new HashSet<>();
        all((x, y, z, b) -> names.add(b.replaceAll("\\[.*", "")));
        // Renamed in 1.20.3 and 1.21.9.
        for (String n : List.of("grass", "short_grass", "chain", "iron_chain")) assertFalse(names.contains(n), n);
        assertTrue(PLAN.count() > 300_000 && PLAN.count() < 700_000, "" + PLAN.count());
    }

    @Test
    void isTheSameEveryTime() {
        HubPlan again = HubPlan.make();
        all((x, y, z, b) -> assertEquals(b, again.at(x, y, z)));
        assertEquals(PLAN.count(), again.count());
    }

    @Test
    void everyFigureHasAPlaceWithRoomAndAFloor() {
        assertEquals(16, HubPlan.pads().size());
        Set<String> places = new HashSet<>();
        Set<String> colours = new HashSet<>();
        for (HubPlan.Pad p : HubPlan.pads()) {
            int x = (int) Math.floor(p.x());
            int z = (int) Math.floor(p.z());
            assertEquals(p.colour() + "_concrete", PLAN.at(x, HubPlan.PARKOUR_Y, z), "stands on a block");
            assertTrue(HubPlan.pads().stream().anyMatch(o -> o.z() == p.z() && o.x() - 0.5 == 0.5 - p.x()), p + " has no twin on the other side");
            for (int y = HubPlan.PARKOUR_Y + 1; y <= HubPlan.PARKOUR_Y + 5; y++) assertNull(PLAN.at(x, y, z), p.toString());
            // Players can stand in front of it.
            int fx = x - (int) Math.round(Math.sin(Math.toRadians(p.yaw())) * 3);
            int fz = z + (int) Math.round(Math.cos(Math.toRadians(p.yaw())) * 3);
            assertNotNull(PLAN.at(fx, HubPlan.PARKOUR_Y - 1, fz), p.toString());
            for (int y = 0; y <= 1; y++) assertTrue(open(PLAN.at(fx, HubPlan.PARKOUR_Y + y, fz)), p + " " + PLAN.at(fx, HubPlan.PARKOUR_Y + y, fz));
            assertTrue(places.add(x + " " + z));
            assertTrue(colours.add(p.colour()));
        }
        // Side by side, near enough to find every one at a glance, and nobody inside another.
        for (HubPlan.Pad a : HubPlan.pads()) {
            assertTrue(Math.hypot(a.x() - HubPlan.SPAWN.x(), a.z() - HubPlan.SPAWN.z()) < 12, a.toString());
            double next = HubPlan.pads().stream().filter(b -> !b.equals(a)).mapToDouble(b -> Math.hypot(a.x() - b.x(), a.z() - b.z())).min().orElseThrow();
            assertTrue(next > 2.2 && next < 4.5, a + " " + next);
        }
        HubPlan.Pad figure = HubPlan.PARKOUR_FIGURE;
        for (int y = 1; y <= 3; y++) assertTrue(open(PLAN.at((int) Math.floor(figure.x()), HubPlan.PARKOUR_Y + y, (int) Math.floor(figure.z()))));
    }

    /** Follows the floor from the arrival past the plate, over the bridge, around the oak and through the tower to the clearing. */
    @Test
    void playersCanWalkFromTheSpawnThroughTheVillage() {
        int feet = (int) HubPlan.SPAWN.y();
        for (int z = (int) HubPlan.SPAWN.z(); z > -84; z--) {
            int x = z <= 9 && z >= -9 ? -8 : z > 50 && z < 60 ? 2 : 0;
            int best = Integer.MIN_VALUE;
            for (int y = feet + 1; y >= feet - 3; y--) {
                String floor = PLAN.at(x, y - 1, z);
                if (floor != null && !floor.equals("water") && (!open(floor) || floor.contains("slab") || floor.contains("stairs"))) {
                    best = y;
                    break;
                }
            }
            assertTrue(best != Integer.MIN_VALUE, "floor at " + x + " " + z + " from " + feet);
            for (int y = 0; y <= 1; y++) assertTrue(open(PLAN.at(x, best + y, z)), "room at " + x + " " + (best + y) + " " + z + ": " + PLAN.at(x, best + y, z));
            feet = best;
        }
        assertEquals("light_weighted_pressure_plate", PLAN.at(0, HubPlan.PARKOUR_Y, HubPlan.PARKOUR_Z));
    }

    @Test
    void theParkourFieldIsEmpty() {
        all((x, y, z, b) -> assertFalse(Math.hypot(x, z - HubPlan.PARKOUR_Z) <= JumpCourse.RADIUS + 1 && y >= HubPlan.PARKOUR_Y + JumpCourse.LOW
                && y <= HubPlan.PARKOUR_Y + 2 + JumpCourse.HIGH, x + " " + y + " " + z + " " + b));
    }

    @Test
    void fencesAndStairsKnowTheirNeighbours() {
        HubCanvas c = new HubCanvas(0, 0, 0, 5, 1, 5);
        c.set(1, 0, 1, "oak_fence");
        c.set(2, 0, 1, "oak_fence");
        c.set(1, 0, 2, "stone");
        c.set(4, 0, 4, "oak_stairs[facing=north]");
        c.set(4, 0, 3, "oak_stairs[facing=west]");
        c.join();
        assertEquals("oak_fence[north=false,east=true,south=true,west=false]", c.at(1, 0, 1));
        assertEquals("oak_stairs[facing=north,half=bottom,shape=outer_left]", c.at(4, 0, 4));
    }
}
