package com.mcserver.discordbot.game.announce;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AnnounceViewTest {

    @Test
    void aLineShowsNumberTextPermissionAndSortedWorlds() {
        assertEquals("#1 Hello", AnnounceView.line(1, Announcement.of("Hello")));
        assertEquals("#2 Sale [needs minecord.vip]", AnnounceView.line(2, new Announcement("Sale", "minecord.vip", Set.of())));
        assertEquals("#3 Hi [worlds: end, nether]", AnnounceView.line(3, new Announcement("Hi", null, Set.of("nether", "end"))));
        assertEquals("#4 Hi [needs a.b] [worlds: w]", AnnounceView.line(4, new Announcement("Hi", "a.b", Set.of("w"))));
    }

    @Test
    void aLongTextIsCutForTheListButNotChanged() {
        Announcement a = Announcement.of("x".repeat(100));
        String line = AnnounceView.line(1, a);
        assertTrue(line.endsWith("..."), line);
        assertEquals("#1 ".length() + 57 + 3, line.length());
        assertEquals(100, a.text().length());
        assertFalse(AnnounceView.line(1, Announcement.of("x".repeat(60))).endsWith("..."));
        assertTrue(AnnounceView.line(1, Announcement.of("x".repeat(61))).endsWith("..."), "61 characters is one over the limit");
    }

    @Test
    void statusSaysHowManyHowOftenAndInWhichOrder() {
        assertEquals("1 announcement, one every 5 minutes, in order order.", AnnounceView.status(1, 300, AnnounceMode.ORDER));
        assertEquals("4 announcements, one every 45 seconds, in random order.", AnnounceView.status(4, 45, AnnounceMode.RANDOM));
        assertTrue(AnnounceView.status(0, 300, AnnounceMode.ORDER).startsWith("No announcements are set"));
    }

    @Test
    void durationsReadNaturally() {
        assertEquals("1 second", AnnounceView.duration(1));
        assertEquals("30 seconds", AnnounceView.duration(30));
        assertEquals("1 minute", AnnounceView.duration(60));
        assertEquals("1 minute 30 seconds", AnnounceView.duration(90));
        assertEquals("5 minutes", AnnounceView.duration(300));
        assertEquals("1 hour", AnnounceView.duration(3600));
        assertEquals("1 hour 30 minutes", AnnounceView.duration(5400));
        assertEquals("24 hours", AnnounceView.duration(86_400));
    }

    @Test
    void problemLinesAreTaggedAndEmptyStaysEmpty() {
        assertEquals(List.of("Announcements: Message 2 is skipped: x"), AnnounceView.problemLines(List.of("Message 2 is skipped: x")));
        assertTrue(AnnounceView.problemLines(List.of()).isEmpty());
    }
}
