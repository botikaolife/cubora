package com.mcserver.discordbot.game.gameevent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mcserver.discordbot.game.gameevent.GameEvent.Repeat;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class EventRulesTest {

    private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");

    private static long at(int month, int day, int hour, int minute) {
        return ZonedDateTime.of(2026, month, day, hour, minute, 0, 0, BERLIN).toEpochSecond();
    }

    private static List<UUID> players(int n) {
        List<UUID> out = new ArrayList<>();
        for (int i = 1; i <= n; i++) out.add(new UUID(0, i));
        return out;
    }

    @Test
    void timesAreReadInTheServersZone() {
        long now = at(12, 22, 17, 0);
        assertEquals(now, EventRules.when("now", now, BERLIN));
        assertEquals(now + 1800, EventRules.when("30m", now, BERLIN));
        assertEquals(at(12, 22, 18, 0), EventRules.when("18:00", now, BERLIN));
        assertEquals(at(12, 23, 9, 30), EventRules.when("9:30", now, BERLIN), "already past today");
        assertEquals(at(12, 24, 18, 0), EventRules.when("2026-12-24T18:00", now, BERLIN));
        for (String bad : List.of("2026-12-21T18:00", "2030-01-01T00:00", "25:99", "30", "soon", "")) assertNull(EventRules.when(bad, now, BERLIN), bad);
        assertEquals(ZoneId.systemDefault(), EventRules.zone("Nowhere/Land"));
    }

    @Test
    void repeatsKeepTheHourWhenTheClocksChangeAndSkipWhatWasMissed() {
        assertEquals(at(3, 29, 18, 0), EventRules.next(at(3, 28, 18, 0), Repeat.DAILY, BERLIN, at(3, 28, 18, 0)));
        assertEquals(at(6, 22, 18, 0), EventRules.next(at(6, 1, 18, 0), Repeat.WEEKLY, BERLIN, at(6, 16, 9, 0)));
    }

    @Test
    void eachReminderComesOnce() {
        List<Integer> m = EventRules.minutes("30, 10,x,1");
        assertEquals(List.of(30, 10, 1), m);
        assertEquals(30, EventRules.reminder(10_000, m, 8199, 8200));
        assertEquals(0, EventRules.reminder(10_000, m, 8200, 8201));
        assertEquals(1, EventRules.reminder(10_000, m, 8199, 9950), "only the latest after a pause");
    }

    @Test
    void roundsAreEvenAndNobodyIsLost() {
        for (int n = 1; n <= 40; n++) {
            for (int max = 2; max <= 9; max++) {
                EventRules.Round r = EventRules.round(players(n), 2, max);
                Set<UUID> all = new HashSet<>(r.byes());
                int total = r.byes().size();
                for (List<UUID> g : r.groups()) {
                    assertTrue(g.size() >= 2 && g.size() <= max);
                    all.addAll(g);
                    total += g.size();
                }
                assertEquals(n, total);
                assertEquals(n, all.size());
                assertTrue(n == 1 || !r.groups().isEmpty(), "somebody plays");
            }
        }
        assertEquals(1, EventRules.round(players(5), 2, 2).byes().size());
    }

    @Test
    void sharedPlacesSkipTheNextOne() {
        GameEvent e = new GameEvent(1, EventType.HUNT, "Hunt", 0, "Admin");
        List<UUID> p = players(4);
        e.score(p.get(0), "Ann", 3);
        e.score(p.get(1), "Bob", 5);
        e.score(p.get(2), "Cid", 5);
        e.entry(p.get(3), "Dan");
        List<List<UUID>> r = e.ranking();
        assertEquals(2, r.size(), "no score, no place");
        assertEquals(3, EventRules.place(r, 1));
        assertEquals("1. Bob, 1. Cid, 3. Ann", EventRules.podium(r, u -> e.entries.get(u).name, 3));
        assertEquals(13, e.total());
        assertEquals(6, EventRules.points(2, 10, 6, 3, 1));
        assertEquals(1, EventRules.points(9, 10, 6, 3, 1));
    }

    @Test
    void optionsAreCheckedAndDefaultsAreValid() {
        for (EventType t : EventType.values()) t.defaults.forEach((k, v) -> assertNull(t.problem(k, v), t + " " + k));
        assertNotNull(EventType.TOURNAMENT.problem("game", "hideseek"));
        assertNotNull(EventType.GOAL.problem("amount", "0"));
        assertNotNull(EventType.HUNT.problem("nothing", "1"));
        assertNotNull(EventType.BOSS.problem("mob", "wither"));
    }
}
