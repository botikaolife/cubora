package com.mcserver.discordbot.game.teleport;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TeleportLogicTest {

    private final AtomicLong now = new AtomicLong(1_000_000);
    private final UUID a = UUID.randomUUID();
    private final UUID b = UUID.randomUUID();
    private final UUID c = UUID.randomUUID();

    // ---- cooldowns

    @Test
    void cooldownCountsDownAndRoundsUp() {
        TeleportCooldowns cd = new TeleportCooldowns(now::get);
        assertEquals(0, cd.remainingSeconds(a, "rtp"));
        cd.start(a, "rtp", 10);
        assertEquals(10, cd.remainingSeconds(a, "rtp"));
        now.addAndGet(1);
        assertEquals(10, cd.remainingSeconds(a, "rtp"), "9.999 s left rounds up");
        now.addAndGet(9_000);
        assertEquals(1, cd.remainingSeconds(a, "rtp"));
        now.addAndGet(1_000);
        assertEquals(0, cd.remainingSeconds(a, "rtp"));
    }

    @Test
    void cooldownsAreSeparatePerKindAndPlayerAndZeroDoesNothing() {
        TeleportCooldowns cd = new TeleportCooldowns(now::get);
        cd.start(a, "rtp", 30);
        cd.start(a, "home", 0);
        assertEquals(0, cd.remainingSeconds(a, "home"));
        assertEquals(0, cd.remainingSeconds(a, "tpa"));
        assertEquals(0, cd.remainingSeconds(b, "rtp"));
        cd.clear(a);
        assertEquals(0, cd.remainingSeconds(a, "rtp"));
    }

    // ---- TPA registry

    @Test
    void newRequestReplacesTheSendersOldOne() {
        TpaRegistry r = new TpaRegistry(now::get);
        TpaRegistry.Request first = r.put(a, b, TpaRegistry.Type.TPA, 60);
        TpaRegistry.Request second = r.put(a, c, TpaRegistry.Type.TPAHERE, 60);
        assertFalse(r.isCurrent(first));
        assertTrue(r.isCurrent(second));
        assertTrue(r.incoming(b).isEmpty());
        assertEquals(List.of(second), r.incoming(c));
        assertSame(second, r.outgoing(a));
    }

    @Test
    void incomingIsOldestFirstAndReplacementMovesToTheEnd() {
        TpaRegistry r = new TpaRegistry(now::get);
        UUID d = UUID.randomUUID();
        TpaRegistry.Request fromA = r.put(a, d, TpaRegistry.Type.TPA, 60);
        TpaRegistry.Request fromB = r.put(b, d, TpaRegistry.Type.TPA, 60);
        assertEquals(List.of(fromA, fromB), r.incoming(d));
        TpaRegistry.Request fromAAgain = r.put(a, d, TpaRegistry.Type.TPAHERE, 60);
        assertEquals(List.of(fromB, fromAAgain), r.incoming(d), "the most recent request is last");
    }

    @Test
    void requestsExpireByTime() {
        TpaRegistry r = new TpaRegistry(now::get);
        r.put(a, b, TpaRegistry.Type.TPA, 60);
        now.addAndGet(59_999);
        assertEquals(1, r.incoming(b).size());
        now.addAndGet(1);
        assertTrue(r.incoming(b).isEmpty());
        assertNull(r.outgoing(a));
    }

    @Test
    void leavingRemovesRequestsInBothDirections() {
        TpaRegistry r = new TpaRegistry(now::get);
        r.put(a, b, TpaRegistry.Type.TPA, 60);
        r.put(c, a, TpaRegistry.Type.TPAHERE, 60);
        List<TpaRegistry.Request> gone = r.removeAllFor(a);
        assertEquals(2, gone.size());
        assertNull(r.outgoing(a));
        assertNull(r.outgoing(c));
        assertTrue(r.incoming(b).isEmpty());
    }

    @Test
    void sendThrottleBlocksSpamAndIsPerSender() {
        TpaRegistry r = new TpaRegistry(now::get);
        assertEquals(0, r.sendWaitSeconds(a, 5));
        r.put(a, b, TpaRegistry.Type.TPA, 60);
        assertEquals(5, r.sendWaitSeconds(a, 5));
        assertEquals(0, r.sendWaitSeconds(c, 5));
        assertEquals(0, r.sendWaitSeconds(a, 0), "0 switches the throttle off");
        now.addAndGet(4_000);
        assertEquals(1, r.sendWaitSeconds(a, 5));
        now.addAndGet(1_000);
        assertEquals(0, r.sendWaitSeconds(a, 5));
    }

    @Test
    void cancellingARequestDoesNotResetTheThrottle() {
        TpaRegistry r = new TpaRegistry(now::get);
        TpaRegistry.Request req = r.put(a, b, TpaRegistry.Type.TPA, 60);
        r.remove(req);
        assertEquals(5, r.sendWaitSeconds(a, 5), "send, cancel, send again must not dodge the gap");
    }

    // ---- RTP planner

    @Test
    void pointsStayInsideTheRing() {
        Random rnd = new Random(7);
        for (int i = 0; i < 5000; i++) {
            RtpPlanner.Point p = RtpPlanner.pick(rnd, 500, 5000, 100, -200, 0, 0, 60_000_000, 1);
            assertNotNull(p);
            double d = Math.hypot(p.x() - 100, p.z() + 200);
            assertTrue(d >= 498 && d <= 5002, "distance " + d);
        }
    }

    @Test
    void ringIsFilledEvenlyByArea() {
        Random rnd = new Random(11);
        int inner = 0;
        int n = 20000;
        for (int i = 0; i < n; i++) {
            RtpPlanner.Point p = RtpPlanner.pick(rnd, 0, 1000, 0, 0, 0, 0, 60_000_000, 1);
            if (Math.hypot(p.x(), p.z()) < 500) inner++;
        }
        // a quarter of the area lies inside half the radius; plain uniform radius would give a half
        assertTrue(inner > n * 0.22 && inner < n * 0.28, "inner share " + (double) inner / n);
    }

    @Test
    void pointsRespectTheWorldBorder() {
        Random rnd = new Random(3);
        int found = 0;
        for (int i = 0; i < 2000; i++) {
            RtpPlanner.Point p = RtpPlanner.pick(rnd, 0, 5000, 0, 0, 0, 0, 1000, 50);
            if (p == null) continue;
            found++;
            assertTrue(Math.abs(p.x() + 0.5) <= 500 - RtpPlanner.BORDER_MARGIN);
            assertTrue(Math.abs(p.z() + 0.5) <= 500 - RtpPlanner.BORDER_MARGIN);
        }
        assertTrue(found > 0);
    }

    @Test
    void ringCompletelyOutsideTheBorderGivesNull() {
        assertNull(RtpPlanner.pick(new Random(1), 2000, 3000, 0, 0, 0, 0, 1000, 50));
    }

    @Test
    void borderCentreOffsetIsHonoured() {
        Random rnd = new Random(5);
        for (int i = 0; i < 1000; i++) {
            RtpPlanner.Point p = RtpPlanner.pick(rnd, 0, 400, 10_000, 10_000, 10_000, 10_000, 400, 50);
            assertNotNull(p);
            assertTrue(Math.abs(p.x() - 10_000) <= 200);
        }
    }

    @Test
    void badRadiiAreNormalised() {
        assertEquals(0, RtpPlanner.minRadius(-5));
        assertEquals(501, RtpPlanner.maxRadius(500, 100));
        assertEquals(1, RtpPlanner.maxRadius(0, 0));
        assertNotNull(RtpPlanner.pick(new Random(2), 500, 100, 0, 0, 0, 0, 60_000_000, 1));
    }
}
