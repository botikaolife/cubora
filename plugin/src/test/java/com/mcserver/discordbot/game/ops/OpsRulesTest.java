package com.mcserver.discordbot.game.ops;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mcserver.discordbot.settings.OpsModules;
import java.net.InetAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class OpsRulesTest {

    @Test
    void anAlertNeedsTimeComesOnceAndThenKeepsQuiet() {
        Watch w = new Watch();
        assertEquals(Watch.Change.NONE, w.see(true, 0, 60, 600));
        assertEquals(Watch.Change.NONE, w.see(true, 50, 60, 600));
        assertEquals(Watch.Change.RAISED, w.see(true, 60, 60, 600));
        assertEquals(Watch.Change.NONE, w.see(true, 5000, 60, 600), "once while it lasts");
        assertEquals(Watch.Change.NONE, w.see(false, 5010, 60, 600));
        assertEquals(Watch.Change.RECOVERED, w.see(false, 5070, 60, 600));

        Watch quiet = new Watch();
        assertEquals(Watch.Change.RAISED, quiet.see(true, 0, 0, 600));
        assertEquals(Watch.Change.RECOVERED, quiet.see(false, 10, 0, 600));
        assertEquals(Watch.Change.NONE, quiet.see(true, 20, 0, 600), "the quiet time is not over");
        assertEquals(Watch.Change.RAISED, quiet.see(true, 600, 0, 600));
    }

    @Test
    void trendSlotsCoverAllTheTime() {
        List<OpsStore.Point> points = List.of(new OpsStore.Point(0, 20, 5, 40, 1), new OpsStore.Point(50, 10, 60, 80, 3), new OpsStore.Point(100, 18, 9, 50, 2));
        List<Trend.Slot> s = Trend.slots(points, 0, 100, 2);
        assertEquals(2, s.size());
        assertEquals(20, s.get(0).tps());
        assertEquals(14, s.get(1).tps());
        assertEquals(10, s.get(1).lowestTps());
        assertEquals(80, s.get(1).memory());
        assertEquals(3, s.stream().mapToInt(Trend.Slot::points).sum(), "the newest point counts too");
        assertEquals("█████░░░░░", Trend.bar(10, 20));
    }

    @Test
    void onlyRealChangesInActivityAreUnusual() {
        List<OpsStore.Day> week = new ArrayList<>();
        for (int i = 0; i < 5; i++) week.add(new OpsStore.Day("d" + i, 20, 1, 9, 0, 1440));
        assertNotNull(Trend.unusual(new OpsStore.Day("x", 8, 0, 3, 0, 1440), week, 50));
        assertNotNull(Trend.unusual(new OpsStore.Day("x", 60, 0, 3, 0, 1440), week, 50));
        assertNull(Trend.unusual(new OpsStore.Day("x", 15, 0, 3, 0, 1440), week, 50));
        assertNull(Trend.unusual(new OpsStore.Day("x", 1, 0, 1, 0, 30), week, 50), "the server hardly ran");
        assertNull(Trend.unusual(new OpsStore.Day("x", 1, 0, 1, 0, 1440), week.subList(0, 2), 50), "too few days to compare with");
        assertNull(Trend.unusual(new OpsStore.Day("x", 1, 0, 1, 0, 1440), week, 0));
    }

    @Test
    void wavesNeedDifferentPeopleAndRealText() {
        WaveDetector w = new WaveDetector();
        assertEquals(1, w.see("join my great server now", false, "a", 0, 20));
        assertEquals(1, w.see("join my great server now", false, "a", 1, 20), "one person repeating is no wave");
        assertEquals(2, w.see("JOIN my great server now!!! 42", false, "b", 2, 20));
        assertEquals(1, w.see("join my great server now", false, "c", 60, 20), "long after the others");
        assertEquals(0, w.see("gg", false, "d", 60, 20));
        assertEquals(1, w.see("evil.com", true, "d", 60, 20), "links count when short too");
        for (int i = 0; i < 2000; i++) w.see("a different message number " + "x".repeat(i % 50), false, "p" + i, 61, 600);
    }

    @Test
    void readsWhatAPrivateMessageSays() {
        assertEquals("hello you there", JoinGuardModule.whispered("/msg Ana hello you there"));
        assertEquals("hi", JoinGuardModule.whispered("/minecraft:tell Ana hi"));
        assertEquals("on my way", JoinGuardModule.whispered("/r on my way"));
        assertNull(JoinGuardModule.whispered("/msg Ana"));
        assertNull(JoinGuardModule.whispered("/home base"));
        assertNull(JoinGuardModule.whispered("/"));
    }

    @Test
    void powersAreStaffPermissionsOnly() {
        assertTrue(StaffPowers.counts("minecord.mod.ban"));
        assertTrue(StaffPowers.counts("minecord.backups.restore"));
        for (String perk : List.of("minecord.*", "minecord.kit.*", "minecord.homes.unlimited", "minecord.rtp.free", "minecord.backpack.large", "minecord.chatfilter.bypass")) assertFalse(StaffPowers.counts(perk), perk);
        assertEquals("op", StaffPowers.of(true, List.of("minecord.a"), n -> true));
        assertEquals("a, b", StaffPowers.of(false, List.of("minecord.b", "minecord.a", "minecord.c"), Set.of("minecord.a", "minecord.b")::contains));
        assertEquals("", StaffPowers.of(false, List.of("minecord.b"), n -> false));
        assertEquals("a, b, c and 2 more", StaffPowers.shorten("a, b, c, d, e"));
    }

    @Test
    void sensitiveActionsMatchByNameOrBeginning() {
        assertTrue(StaffPowers.sensitive("ban", OpsModules.SENSITIVE));
        assertTrue(StaffPowers.sensitive("maintenance-on", OpsModules.SENSITIVE));
        assertTrue(StaffPowers.sensitive("Privacy.Approve", OpsModules.SENSITIVE));
        assertFalse(StaffPowers.sensitive("banner", OpsModules.SENSITIVE));
        assertFalse(StaffPowers.sensitive("anything", ""));
        assertFalse(StaffPowers.sensitive("anything", "ban, ,"));
    }

    @Test
    void addressMarksSayOnlySameOrNot() throws Exception {
        Path dir = Files.createTempDirectory("minecord-marks");
        AddressMarks m = new AddressMarks(dir);
        String a = m.mark(InetAddress.getByName("203.0.113.7"));
        assertEquals(a, new AddressMarks(dir).mark(InetAddress.getByName("203.0.113.7")), "the key is kept");
        assertNotEquals(a, m.mark(InetAddress.getByName("203.0.113.8")));
        assertNotEquals(a, new AddressMarks(Files.createTempDirectory("minecord-marks")).mark(InetAddress.getByName("203.0.113.7")), "another server can't compare");
        assertNull(m.mark(InetAddress.getByName("127.0.0.1")));
        assertNull(m.mark(InetAddress.getByName("192.168.1.5")), "behind a proxy everyone has this one");
        assertFalse(FileAccess.othersCanRead(dir.resolve(AddressMarks.KEY_FILE)));
    }
}
