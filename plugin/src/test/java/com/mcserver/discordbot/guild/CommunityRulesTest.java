package com.mcserver.discordbot.guild;

import com.mcserver.discordbot.guild.antiraid.RaidDetector;
import com.mcserver.discordbot.guild.apps.ApplicationStore;
import com.mcserver.discordbot.guild.events.EventTime;
import com.mcserver.discordbot.guild.giveaway.GiveawayRules;
import com.mcserver.discordbot.guild.logs.LogType;
import com.mcserver.discordbot.guild.logs.MessageCache;
import com.mcserver.discordbot.guild.roles.RoleMenu;
import com.mcserver.discordbot.guild.starboard.StarboardRules;
import com.mcserver.discordbot.guild.status.StatusFormat;
import com.mcserver.discordbot.guild.tickets.TicketForm;
import com.mcserver.discordbot.guild.verify.VerifyRules;
import com.mcserver.discordbot.guild.voice.VoiceRules;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CommunityRulesTest {

    @Test
    void verifyChecksAgeLinkAndAnswer() {
        assertNull(VerifyRules.refusal(10, 7, false, false, false));
        assertTrue(VerifyRules.refusal(5, 7, true, false, false).contains("2 days"));
        assertTrue(VerifyRules.refusal(6, 7, true, false, false).contains("1 day."));
        assertTrue(VerifyRules.refusal(10, 0, false, true, false).contains("/link"));
        assertEquals("You are already verified.", VerifyRules.refusal(0, 99, false, true, true));
        VerifyRules.Question q = VerifyRules.question(new Random(1));
        assertTrue(VerifyRules.correct(" " + q.answer() + " ", q.answer()));
        assertFalse(VerifyRules.correct("x", q.answer()));
        assertFalse(VerifyRules.correct(null, 3));
    }

    @Test
    void roleMenusRoundTripAndSwapInSingleChoice() {
        Map<String, String> roles = new LinkedHashMap<>();
        roles.put("111111111111111111", "Red;team=1");
        roles.put("222222222222222222", "Blue");
        String raw = RoleMenu.formatRoles(roles);
        Map<String, String> back = RoleMenu.parseRoles(raw);
        assertEquals("Red,team-1", back.get("111111111111111111"), "separators can't break the stored list");
        assertEquals(2, back.size());
        RoleMenu single = new RoleMenu(1, "g", "Teams", true, back, null, null);
        assertEquals(List.of("111111111111111111"), single.toRemoveWhenPicking("222222222222222222", List.of("111111111111111111", "999")));
        RoleMenu multi = new RoleMenu(1, "g", "Teams", false, back, null, null);
        assertTrue(multi.toRemoveWhenPicking("222222222222222222", List.of("111111111111111111")).isEmpty());
        assertEquals("Role", RoleMenu.cleanLabel("  "));
        assertEquals(80, RoleMenu.cleanLabel("x".repeat(200)).length());
    }

    @Test
    void raidModeStartsOnAFloodAndLastsPastTheLastJoin() {
        RaidDetector d = new RaidDetector();
        assertEquals(RaidDetector.Result.NORMAL, d.join("g", 100, 3, 10, 60));
        assertEquals(RaidDetector.Result.NORMAL, d.join("g", 101, 3, 10, 60));
        assertEquals(RaidDetector.Result.RAID_STARTED, d.join("g", 102, 3, 10, 60));
        assertEquals(RaidDetector.Result.IN_RAID, d.join("g", 150, 3, 10, 60));
        assertTrue(d.inRaid("g", 200), "extended by the join at 150");
        assertFalse(d.inRaid("g", 211));
        assertFalse(d.inRaid("other", 150), "servers are separate");
        d.lift("g");
        assertFalse(d.inRaid("g", 151));
        assertEquals(RaidDetector.Result.NORMAL, d.join("g", 300, 3, 10, 60));
        assertEquals(RaidDetector.Result.NORMAL, d.join("g", 320, 3, 10, 60), "old joins fall out of the window");
        d.start("g", 400, 30);
        assertEquals(30, d.remaining("g", 400));
        assertTrue(RaidDetector.suspicious(2, 7));
        assertFalse(RaidDetector.suspicious(30, 7));
        assertTrue(RaidDetector.suspicious(3000, 0), "0 = every joiner during a raid");
    }

    @Test
    void messageCacheKeepsOnlyTheNewest() {
        MessageCache c = new MessageCache(2);
        c.put("1", "g", "c", "a", "one");
        c.put("2", "g", "c", "a", "two");
        c.put("3", "g", "c", "a", "x".repeat(5000));
        assertNull(c.get("1"));
        assertEquals(MessageCache.MAX_CONTENT, c.get("3").content().length());
        assertEquals("two", c.remove("2").content());
        assertEquals(1, c.size());
        assertEquals(LogType.VOICE, LogType.byKey(" Voice ").orElseThrow());
        assertTrue(LogType.byKey("nope").isEmpty());
    }

    @Test
    void ticketFormsFitTheModalAndTranscriptsReadWell() {
        assertEquals(List.of(TicketForm.DEFAULT_QUESTION), TicketForm.questions(List.of(" ")));
        List<String> many = TicketForm.questions(List.of("1", "2", "3", "4", "5", "6", "x".repeat(80)));
        assertEquals(5, many.size());
        assertEquals(45, TicketForm.questions(List.of("y".repeat(60))).get(0).length());
        assertEquals(List.of("Appeal ban"), TicketForm.topics(List.of("Appeal:ban")), "colons would break component ids");
        assertEquals(List.of(TicketForm.DEFAULT_TOPIC), TicketForm.topics(List.of()));
        String answers = TicketForm.answers(List.of("Q1", "Q2"), List.of("A1"));
        assertTrue(answers.contains("**Q1**\nA1") && answers.endsWith("**Q2**\n-"));
        assertEquals("[1970-01-01 00:01] bob: hi [attachment: u]", TicketForm.line(60, "bob", "hi", List.of("u")));
        assertTrue(TicketForm.header(4, "S", "bob", "Support", 0).startsWith("Ticket #4 in S"));
        assertTrue(TicketForm.validRating(5) && !TicketForm.validRating(0) && !TicketForm.validRating(6));
    }

    @Test
    void giveawayDurationsAndFairPicks() {
        assertEquals(1800, GiveawayRules.parseDuration("30m"));
        assertEquals(129600, GiveawayRules.parseDuration("1d12h"));
        assertEquals(600, GiveawayRules.parseDuration("10"), "a bare number is minutes");
        assertEquals(604800, GiveawayRules.parseDuration("1w"));
        assertEquals(-1, GiveawayRules.parseDuration("soon"));
        assertEquals(-1, GiveawayRules.parseDuration("1h banana"));
        assertNotNull(GiveawayRules.durationProblem(30));
        assertNotNull(GiveawayRules.durationProblem(-1));
        assertNull(GiveawayRules.durationProblem(3600));
        List<String> entries = List.of("a", "b", "c", "d");
        List<String> winners = GiveawayRules.pick(entries, 3, List.of("a"), new Random(4));
        assertEquals(3, winners.size());
        assertFalse(winners.contains("a"), "earlier winners are not picked again");
        assertEquals(3, new HashSet<>(winners).size(), "no one wins twice");
        assertEquals(2, GiveawayRules.pick(List.of("a", "b"), 5, List.of(), new Random()).size());
        // Every entry can win.
        Set<String> seen = new HashSet<>();
        Random r = new Random(7);
        for (int i = 0; i < 200; i++) seen.addAll(GiveawayRules.pick(entries, 1, List.of(), r));
        assertEquals(Set.copyOf(entries), seen);
        assertEquals(List.of("1", "2"), GiveawayRules.splitIds("1,,2"));
    }

    @Test
    void eventTimesUseTheServerTimeZone() {
        ZoneId berlin = ZoneId.of("Europe/Berlin");
        long now = LocalDateTime.of(2026, 12, 21, 12, 0).atZone(berlin).toEpochSecond();
        assertEquals(LocalDateTime.of(2026, 12, 25, 18, 0).atZone(berlin).toEpochSecond(), EventTime.parse("2026-12-25 18:00", berlin, now));
        assertEquals(LocalDateTime.of(2026, 12, 25, 18, 0).atZone(berlin).toEpochSecond(), EventTime.parse("25.12.2026 18:00", berlin, now));
        assertEquals(now + 7200, EventTime.parse("in 2h", berlin, now));
        assertEquals(LocalDateTime.of(2026, 12, 21, 18, 0).atZone(berlin).toEpochSecond(), EventTime.parse("18:00", berlin, now));
        assertEquals(LocalDateTime.of(2026, 12, 22, 9, 0).atZone(berlin).toEpochSecond(), EventTime.parse("9:00", berlin, now),
                "a time already passed today means tomorrow");
        assertEquals(-1, EventTime.parse("next friday", berlin, now));
        assertNotNull(EventTime.problem(now - 1, now));
        assertNotNull(EventTime.problem(-1, now));
        assertNull(EventTime.problem(now + 60, now));
        assertEquals(ZoneId.of("UTC"), EventTime.zone("Not/AZone"));
        assertTrue(EventTime.validZone("America/New_York"));
        assertFalse(EventTime.validZone("Mars/Base"));
    }

    @Test
    void starboardCountsFairlyAndSkipsItsOwnChannel() {
        assertTrue(StarboardRules.eligibleChannel("1", "2", List.of(), false));
        assertFalse(StarboardRules.eligibleChannel("2", "2", List.of(), false));
        assertFalse(StarboardRules.eligibleChannel("1", "2", List.of("1"), false));
        assertFalse(StarboardRules.eligibleChannel("1", "2", List.of(), true), "age-restricted channels never");
        assertEquals(StarboardRules.Action.POST, StarboardRules.decide(3, 3, false));
        assertEquals(StarboardRules.Action.NONE, StarboardRules.decide(2, 3, false));
        assertEquals(StarboardRules.Action.UPDATE, StarboardRules.decide(1, 3, true));
        assertEquals(2, StarboardRules.countable(4, true, 1));
        assertEquals(0, StarboardRules.countable(1, true, 1));
    }

    @Test
    void applicationNamesAndDecisions() {
        assertEquals("staff", ApplicationStore.formName(" Staff "));
        assertNull(ApplicationStore.formName("staff team"));
        assertNull(ApplicationStore.formName("x".repeat(21)));
        assertTrue(ApplicationStore.canMove(ApplicationStore.Status.PENDING, ApplicationStore.Status.INTERVIEW));
        assertTrue(ApplicationStore.canMove(ApplicationStore.Status.INTERVIEW, ApplicationStore.Status.ACCEPTED));
        assertFalse(ApplicationStore.canMove(ApplicationStore.Status.ACCEPTED, ApplicationStore.Status.DENIED), "decided stays decided");
        assertFalse(ApplicationStore.canMove(ApplicationStore.Status.INTERVIEW, ApplicationStore.Status.PENDING));
        assertFalse(ApplicationStore.canMove(ApplicationStore.Status.INTERVIEW, ApplicationStore.Status.INTERVIEW));
    }

    @Test
    void voiceRoomsAndStatusCounters() {
        assertEquals("Alex's room", VoiceRules.roomName("", "Alex"));
        assertEquals("Game night with Alex", VoiceRules.roomName("Game night with {name}", "Alex\n"));
        assertEquals(100, VoiceRules.roomName("{name}", "x".repeat(300)).length());
        assertEquals(-1, VoiceRules.limit(100));
        assertEquals(0, VoiceRules.limit(0));
        assertTrue(VoiceRules.mayClaim(false, true));
        assertFalse(VoiceRules.mayClaim(true, true));
        assertTrue(VoiceRules.mayControl(false, true));
        assertFalse(VoiceRules.mayControl(false, false));
        Map<String, String> v = Map.of("humans", "12", "online", "3");
        assertEquals("Members: 12 | MC 3", StatusFormat.render("Members: {humans} | MC {online}", v));
        List<StatusFormat.Counter> counters = List.of(new StatusFormat.Counter("1", "A=B;C"), new StatusFormat.Counter("2", "x"));
        List<StatusFormat.Counter> back = StatusFormat.parse(StatusFormat.format(counters));
        assertEquals(2, back.size());
        assertEquals("A-B,C", back.get(0).template());
        assertTrue(StatusFormat.due(0, 600, 600));
        assertFalse(StatusFormat.due(100, 600, 600));
    }
}
