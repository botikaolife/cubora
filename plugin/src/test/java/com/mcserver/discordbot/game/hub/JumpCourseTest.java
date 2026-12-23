package com.mcserver.discordbot.game.hub;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Random;
import org.junit.jupiter.api.Test;

class JumpCourseTest {

    private static final JumpCourse.Cell MIDDLE = new JumpCourse.Cell(100, 65, -40);

    private static double flat(JumpCourse.Cell a, JumpCourse.Cell b) {
        return Math.hypot(a.x() - b.x(), a.z() - b.z());
    }

    @Test
    void neverEndsNeverLeavesTheFieldAndIsAlwaysWithinReach() {
        for (int seed = 0; seed < 40; seed++) {
            JumpCourse course = new JumpCourse(MIDDLE, new Random(seed));
            JumpCourse.Cell at = course.first(c -> true);
            JumpCourse.Cell before = null;
            for (int i = 0; i < 1500; i++) {
                JumpCourse.Cell from = at;
                JumpCourse.Cell last = before;
                // As in the game: not beside or above the block the player came from.
                JumpCourse.Cell next = course.next(at, i, c -> last == null || Math.max(Math.abs(c.x() - last.x()), Math.abs(c.z() - last.z())) > 1);
                assertNotNull(next, "seed " + seed + ", jump " + i);
                int up = next.y() - from.y();
                assertTrue(Math.abs(up) <= 1);
                assertTrue(flat(from, next) >= 2 && flat(from, next) <= JumpCourse.reach(up), from + " to " + next);
                assertTrue(flat(MIDDLE, next) <= JumpCourse.RADIUS);
                assertTrue(next.y() - MIDDLE.y() >= JumpCourse.LOW - 1 && next.y() - MIDDLE.y() <= JumpCourse.HIGH + 1);
                before = at;
                at = next;
            }
        }
    }

    @Test
    void startsEasy() {
        JumpCourse course = new JumpCourse(MIDDLE, new Random(3));
        JumpCourse.Cell at = course.first(c -> true);
        for (int i = 0; i < 200; i++) assertTrue(flat(at, course.next(at, 0, c -> true)) <= 2.9);
    }

    @Test
    void saysWhenThereIsNoRoom() {
        JumpCourse course = new JumpCourse(MIDDLE, new Random(1));
        assertNull(course.first(c -> false));
        assertNull(course.next(MIDDLE, 0, c -> false));
    }
}
