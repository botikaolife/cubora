package com.mcserver.discordbot.game.arena;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mcserver.discordbot.game.SavedLocation;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ArenaRulesTest {

    private static final UUID A = new UUID(0, 1);
    private static final UUID B = new UUID(0, 2);
    private static final UUID C = new UUID(0, 3);

    @Test
    void theLastOneStandingWinsAndTheOthersAreRankedByWhenTheyWentOut() {
        Standing s = new Standing(GameKind.SPLEEF, List.of(A, B, C));
        assertFalse(s.decided(0));
        assertTrue(s.out(B));
        assertFalse(s.out(B), "nobody goes out twice");
        assertFalse(s.decided(0));
        s.out(A);
        assertTrue(s.decided(0));
        assertEquals(List.of(List.of(C), List.of(A), List.of(B)), s.places());
    }

    @Test
    void timeRunningOutWithTwoLeftIsADraw() {
        Standing s = new Standing(GameKind.SUMO, List.of(A, B, C));
        s.out(C);
        assertTrue(s.winners().isEmpty());
        assertEquals(List.of(List.of(), List.of(A, B), List.of(C)), s.places());
    }

    @Test
    void parkourRanksOnlyWhoFinished() {
        Standing s = new Standing(GameKind.PARKOUR, List.of(A, B, C));
        s.finish(B);
        s.finish(A);
        s.out(C);
        assertTrue(s.decided(0));
        assertEquals(List.of(List.of(B), List.of(A)), s.places());
        assertTrue(new Standing(GameKind.PARKOUR, List.of(A)).winners().isEmpty());
    }

    @Test
    void hidersWinWhenOneIsLeftAndSeekersWhenAllAreFound() {
        Standing s = new Standing(GameKind.HIDESEEK, List.of(A, B, C));
        s.seeker(A);
        s.out(B);
        assertEquals(List.of(C), s.winners());
        assertTrue(s.decided(0), "no seeker is left");
        s.out(C);
        assertEquals(List.of(A), s.winners());
        assertEquals(1, Standing.seekersFor(5));
        assertEquals(2, Standing.seekersFor(12));
    }

    @Test
    void aPlayerWaitsInOneLineAndLeavesItInOrder() {
        QueueBook q = new QueueBook();
        q.join(A, 1);
        q.join(B, 1);
        q.join(A, 1);
        q.join(C, 1);
        q.join(B, 2);
        assertEquals(2, q.size(1));
        assertEquals(2L, q.of(B));
        assertEquals(List.of(A), q.take(1, 1));
        assertNull(q.of(A));
        assertEquals(List.of(C), q.clear(1));
        assertEquals(List.of(), q.take(9, 5));
    }

    @Test
    void everyReadyMadeArenaCanOpenAndSurvivesTheDatabase() {
        for (GameKind g : GameKind.values()) {
            if (!Blueprint.has(g)) continue;
            Arena a = new Arena(1, "x", g);
            Blueprint b = new Blueprint(g, 100, 64, -200);
            b.setUp(a, "world");
            assertEquals(List.of(), a.missing(), g.name());
            assertTrue(a.spawns.size() >= g.min, g.name());
            for (SavedLocation s : a.spawns) {
                int x = (int) Math.floor(s.x());
                int y = (int) Math.floor(s.y());
                int z = (int) Math.floor(s.z());
                assertEquals("AIR", b.at(x, y, z), g + " spawn is free");
                assertEquals("AIR", b.at(x, y + 1, z), g + " head is free");
                assertFalse(b.at(x, y - 1, z).equals("AIR"), g + " spawn has ground");
            }
            Arena back = Arena.read(1, "x", g, true, a.write());
            assertEquals(a.write(), back.write());
            assertEquals(List.of(), back.missing());
            if (g.breaksFloor()) {
                assertEquals(a.floor.size(), back.floor.size());
                assertTrue(back.floor.has(100, 70, -200));
                assertFalse(back.floor.has(100, 71, -200));
                assertFalse(back.floor.has(100, 700, -200));
            }
        }
    }

    @Test
    void anArenaSaysWhatIsMissing() {
        Arena a = new Arena(1, "x", GameKind.SPLEEF);
        assertEquals(3, a.missing().size());
        a.world = "world";
        a.cornerA = new int[] {10, 80, 10};
        a.cornerB = new int[] {0, 60, 0};
        a.spawns.add(new SavedLocation("world", 50, 70, 5, 0, 0));
        assertTrue(a.missing().contains("spawns inside the box"));
        a.cornerB = new int[] {5000, 60, 5000};
        assertTrue(a.missing().get(0).startsWith("a smaller box"));
        Arena flat = new Arena(2, "y", GameKind.PARKOUR);
        flat.world = "world";
        flat.cornerA = new int[] {0, 60, 0};
        flat.cornerB = new int[] {9, 70, 9};
        flat.finish = new int[] {5, 61, 5};
        flat.spawns.add(new SavedLocation("world", 1, 61, 1, 0, 0));
        assertEquals(List.of(), flat.missing(), "a course on the ground needs no out height");
        flat.out = 65.0;
        assertEquals(1, flat.missing().size());
        assertNull(Floor.read("SNOW_BLOCK:!!", a.region()));
        assertNull(Floor.read(null, a.region()));
    }
}
