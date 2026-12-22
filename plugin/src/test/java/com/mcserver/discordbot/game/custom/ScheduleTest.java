package com.mcserver.discordbot.game.custom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.LocalDateTime;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;

class ScheduleTest {

    private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");

    private static long at(String text) {
        return LocalDateTime.parse(text).atZone(BERLIN).toEpochSecond();
    }

    private static long next(String schedule, String after) {
        return Schedule.parse(schedule).next(0, at(after), BERLIN);
    }

    @Test
    void findsTheNextTime() {
        assertEquals(at("2026-12-22T18:00"), next("daily 18:00", "2026-12-22T17:59"));
        assertEquals(at("2026-12-23T18:00"), next("daily 18:00", "2026-12-22T18:00"));
        assertEquals(at("2026-12-25T09:05"), next("weekly mon,fri 9:05", "2026-12-22T12:00")); // a Tuesday
        assertEquals(at("2027-02-28T10:00"), next("monthly 31 10:00", "2027-01-31T10:00"));
        assertEquals(at("2026-12-24T18:00"), next("once 2026-12-24T18:00", "2026-12-22T12:00"));
        assertEquals(-1, next("once 2026-12-24T18:00", "2026-12-24T18:00"));
    }

    @Test
    void keepsTheClockTimeWhenTheClocksChange() {
        assertEquals(at("2027-03-28T18:00"), next("daily 18:00", "2027-03-27T18:00"));
        assertEquals(23 * 3600, next("daily 18:00", "2027-03-27T18:00") - at("2027-03-27T18:00"));
    }

    @Test
    void everyKeepsItsRhythmAfterAPause() {
        Schedule s = Schedule.parse("every 30m");
        assertEquals(1000 + 1800, s.next(0, 1000, BERLIN));
        assertEquals(1000 + 3 * 1800, s.next(1000, 1000 + 2 * 1800 + 5, BERLIN));
    }

    @Test
    void refusesWhatItCannotRead() {
        assertNull(Schedule.parse("join"));
        for (String bad : new String[] {"every 5s", "every", "daily 25:00", "daily", "weekly 18:00", "weekly someday 18:00", "monthly 32 10:00", "once tomorrow"}) {
            assertThrows(IllegalArgumentException.class, () -> Schedule.parse(bad), bad);
        }
    }
}
