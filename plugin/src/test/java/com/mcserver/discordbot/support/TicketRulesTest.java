package com.mcserver.discordbot.support;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Optional;
import org.junit.jupiter.api.Test;

class TicketRulesTest {

    private static final String ID = "123456789012345678";

    @Test
    void channelNameIsLowerCaseSafeAndEndsWithTheIdTail() {
        assertEquals("ticket-steve-5678", TicketRules.channelName("Steve", ID));
        assertEquals("ticket-cool-guy-5678", TicketRules.channelName("Cool_Guy!!", ID));
    }

    @Test
    void twoMembersWithTheSameNameGetDifferentChannels() {
        assertNotEquals(TicketRules.channelName("steve", "111111111111111111"),
                TicketRules.channelName("Steve", "222222222222222222"));
    }

    @Test
    void aNameWithNoUsableCharactersStillGetsAChannel() {
        assertEquals("ticket-345678", TicketRules.channelName("\uD83D\uDE00\u00E9\u00E9", ID));
        assertEquals("ticket-345678", TicketRules.channelName("", ID));
        assertEquals("ticket-345678", TicketRules.channelName(null, ID));
    }

    @Test
    void longNamesAreCutWithoutATrailingDashAndStayUnderDiscordsLimit() {
        assertEquals("ticket-" + "a".repeat(19) + "-5678",
                TicketRules.channelName("a".repeat(19) + "!!" + "b".repeat(30), ID), "cut at 20 lands on a dash, which is dropped");
        assertEquals("ticket-" + "a".repeat(18) + "-b-5678",
                TicketRules.channelName("a".repeat(18) + "!!" + "b".repeat(30), ID));
        assertTrue(TicketRules.channelName("x".repeat(32), ID).length() <= 100);
    }

    @Test
    void channelNameWithoutAnIdStillWorks() {
        assertEquals("ticket-steve-0000", TicketRules.channelName("steve", null));
    }

    @Test
    void ownerRoundTripsThroughTheTopic() {
        assertEquals("ticket-owner:" + ID, TicketRules.topicFor(ID));
        assertEquals(Optional.of(ID), TicketRules.ownerOf(TicketRules.topicFor(ID)));
    }

    @Test
    void onlyAnExactMarkerCountsAsATicket() {
        assertEquals(Optional.empty(), TicketRules.ownerOf(null));
        assertEquals(Optional.empty(), TicketRules.ownerOf("General chat"));
        assertEquals(Optional.empty(), TicketRules.ownerOf("ticket-owner:"));
        assertEquals(Optional.empty(), TicketRules.ownerOf("ticket-owner:abc"));
        assertEquals(Optional.empty(), TicketRules.ownerOf("ticket-owner:" + ID + " extra"));
        assertEquals(Optional.empty(), TicketRules.ownerOf("ticket-owner:123"));
        assertEquals(Optional.empty(), TicketRules.ownerOf(" ticket-owner:" + ID));
    }

    @Test
    void topicForRefusesANonId() {
        assertThrows(IllegalArgumentException.class, () -> TicketRules.topicFor("steve"));
        assertThrows(IllegalArgumentException.class, () -> TicketRules.topicFor(null));
    }

    @Test
    void perMemberLimitIsKeptInRange() {
        assertEquals(1, TicketRules.perMember(null));
        assertEquals(1, TicketRules.perMember(0));
        assertEquals(5, TicketRules.perMember(50));
        assertEquals(3, TicketRules.perMember(3));
    }

    @Test
    void openIsRefusedAtTheMembersLimit() {
        assertNull(TicketRules.refuseOpen(0, 1, 0, false));
        assertEquals("You already have an open ticket. Close it before opening another.",
                TicketRules.refuseOpen(1, 1, 0, false));
        assertNull(TicketRules.refuseOpen(2, 3, 0, false));
        String many = TicketRules.refuseOpen(3, 3, 0, false);
        assertTrue(many.contains("3 open tickets") && many.contains("limit is 3"), many);
    }

    @Test
    void openIsRefusedWhenTheCategoryIsFullButOnlyWithACategory() {
        assertNull(TicketRules.refuseOpen(0, 1, 49, true));
        assertTrue(TicketRules.refuseOpen(0, 1, 50, true).contains("category is full"));
        assertNull(TicketRules.refuseOpen(0, 1, 500, false), "no category: the server-wide limit is not this rule's");
    }

    @Test
    void theMembersOwnLimitIsReportedBeforeAFullCategory() {
        assertTrue(TicketRules.refuseOpen(1, 1, 50, true).startsWith("You already have"));
    }

    @Test
    void closeNeedsOwnerStaffOrAdministrator() {
        assertTrue(TicketRules.canClose(true, false, false));
        assertTrue(TicketRules.canClose(false, true, false));
        assertTrue(TicketRules.canClose(false, false, true));
        assertFalse(TicketRules.canClose(false, false, false));
    }
}
