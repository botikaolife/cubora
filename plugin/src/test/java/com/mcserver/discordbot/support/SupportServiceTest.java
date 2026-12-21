package com.mcserver.discordbot.support;

import static org.junit.jupiter.api.Assertions.*;

import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class SupportServiceTest {

    private final Map<String, String> values = new HashMap<>();
    private final SupportService svc = new SupportService(new SupportSettings((g, k) -> values.get(g + "|" + k)));

    @Test
    void aSuggestionIsCleanedAndThenTheMemberMustWait() {
        SupportService.Verdict first = svc.suggest("g", "u", "  add   a /back menu \n\n\n please ", 0);
        assertTrue(first.ok());
        assertEquals("add   a /back menu\n\nplease", first.text());
        SupportService.Verdict second = svc.suggest("g", "u", "again", 10_000);
        assertFalse(second.ok());
        assertEquals("Slow down: you can suggest again in 50 seconds.", second.error());
        assertTrue(svc.suggest("g", "u", "again", 60_000).ok(), "the cooldown ends exactly on time");
    }

    @Test
    void aRefusedTextCostsNoTurn() {
        assertEquals("Please include your suggestion.", svc.suggest("g", "u", "   ", 0).error());
        SupportService.Verdict tooLong = svc.suggest("g", "u", "x".repeat(1001), 0);
        assertTrue(tooLong.error().contains("1001") && tooLong.error().contains("1000"), "both numbers named");
        assertTrue(svc.suggest("g", "u", "fine", 1).ok(), "the refusals above did not start the cooldown");
    }

    @Test
    void cooldownsAreKeptPerMemberPerServerAndPerKind() {
        assertTrue(svc.suggest("g", "u", "a", 0).ok());
        assertTrue(svc.suggest("g", "other", "a", 0).ok(), "another member");
        assertTrue(svc.suggest("h", "u", "a", 0).ok(), "another server");
        assertTrue(svc.report("g", "u", "a", 0).ok(), "a report is not held back by a suggestion");
        assertFalse(svc.report("g", "u", "a", 5_000).ok());
        assertEquals("Slow down: you can send another report in 25 seconds.", svc.report("g", "u", "a", 5_000).error());
    }

    @Test
    void theCooldownComesFromTheSettingAndZeroSwitchesItOff() {
        values.put("g|suggestion-cooldown-seconds", "0");
        assertTrue(svc.suggest("g", "u", "a", 0).ok());
        assertTrue(svc.suggest("g", "u", "b", 0).ok());
        values.put("g|report-cooldown-seconds", "10");
        assertTrue(svc.report("g", "u", "a", 0).ok());
        assertEquals("Slow down: you can send another report in 1 second.", svc.report("g", "u", "a", 9_500).error());
    }

    @Test
    void aPostThatFailedGivesTheTurnBack() {
        assertTrue(svc.suggest("g", "u", "a", 0).ok());
        svc.suggestionFailed("g", "u");
        assertTrue(svc.suggest("g", "u", "a", 1).ok());
        assertTrue(svc.report("g", "u", "a", 0).ok());
        svc.reportFailed("g", "u");
        assertTrue(svc.report("g", "u", "a", 1).ok());
    }

    @Test
    void aMassMentionInAReportIsDefused() {
        String text = svc.report("g", "u", "@everyone is griefing", 0).text();
        assertFalse(text.contains("@everyone"));
        assertTrue(text.startsWith("@\u200Beveryone"));
    }

    @Test
    void aTicketReasonMayBeMissingButNotTooLong() {
        assertEquals("No reason given", svc.ticketReason(null).text());
        assertEquals("No reason given", svc.ticketReason("   ").text());
        assertEquals("Lost my plot", svc.ticketReason("  Lost my plot ").text());
        assertTrue(svc.ticketReason("x".repeat(500)).ok());
        SupportService.Verdict tooLong = svc.ticketReason("x".repeat(501));
        assertFalse(tooLong.ok());
        assertTrue(tooLong.error().contains("501") && tooLong.error().contains("500"));
    }

    @Test
    void theTicketLimitComesFromTheSettingAndTheOwnLimitIsReportedBeforeAFullCategory() {
        assertNull(svc.refuseTicket("g", 0, 0, false));
        assertEquals("You already have an open ticket. Close it before opening another.", svc.refuseTicket("g", 1, 0, false));
        values.put("g|ticket-max-per-member", "2");
        assertNull(svc.refuseTicket("g", 1, 10, true));
        assertTrue(svc.refuseTicket("g", 2, 10, true).contains("limit is 2"));
        assertTrue(svc.refuseTicket("g", 2, 50, true).contains("limit is 2"), "own limit first");
        assertTrue(svc.refuseTicket("g", 0, 50, true).contains("category is full"));
        assertNull(svc.refuseTicket("g", 0, 50, false), "no category set: the category count is not used");
    }
}
