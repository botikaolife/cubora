package com.mcserver.discordbot.support;

import static org.junit.jupiter.api.Assertions.*;

import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class SupportSettingsTest {

    private static SupportSettings with(Map<String, String> values) {
        return new SupportSettings((guild, key) -> values.get(guild + "|" + key));
    }

    @Test
    void nothingSetGivesTheDocumentedDefaults() {
        SupportSettings s = with(new HashMap<>());
        assertEquals("", s.suggestionChannelId("g"));
        assertEquals(60, s.suggestionCooldown("g"));
        assertEquals(30, s.reportCooldown("g"));
        assertEquals(1, s.ticketMaxPerMember("g"));
    }

    @Test
    void validValuesAreUsedAndTrimmed() {
        Map<String, String> m = new HashMap<>();
        m.put("g|suggestion-channel-id", " 123456789012345678 ");
        m.put("g|suggestion-cooldown-seconds", " 120 ");
        m.put("g|report-cooldown-seconds", "0");
        m.put("g|ticket-max-per-member", "3");
        SupportSettings s = with(m);
        assertEquals("123456789012345678", s.suggestionChannelId("g"));
        assertEquals(120, s.suggestionCooldown("g"));
        assertEquals(0, s.reportCooldown("g"), "0 switches the cooldown off");
        assertEquals(3, s.ticketMaxPerMember("g"));
    }

    @Test
    void numbersAreKeptInRangeNotRejected() {
        Map<String, String> m = new HashMap<>();
        m.put("g|suggestion-cooldown-seconds", "99999");
        m.put("g|report-cooldown-seconds", "-5");
        m.put("g|ticket-max-per-member", "40");
        SupportSettings s = with(m);
        assertEquals(3600, s.suggestionCooldown("g"));
        assertEquals(0, s.reportCooldown("g"));
        assertEquals(5, s.ticketMaxPerMember("g"));
        m.put("g|ticket-max-per-member", "0");
        assertEquals(1, s.ticketMaxPerMember("g"), "at least one ticket must be allowed");
    }

    @Test
    void junkFallsBackToTheDefaultAndNeverThrows() {
        Map<String, String> m = new HashMap<>();
        m.put("g|suggestion-channel-id", "not-an-id");
        m.put("g|suggestion-cooldown-seconds", "soon");
        m.put("g|report-cooldown-seconds", "99999999999999999999");
        m.put("g|ticket-max-per-member", "  ");
        SupportSettings s = with(m);
        assertEquals("", s.suggestionChannelId("g"));
        assertEquals(60, s.suggestionCooldown("g"));
        assertEquals(30, s.reportCooldown("g"));
        assertEquals(1, s.ticketMaxPerMember("g"));
    }

    @Test
    void settingsAreKeptPerGuild() {
        Map<String, String> m = new HashMap<>();
        m.put("a|ticket-max-per-member", "4");
        SupportSettings s = with(m);
        assertEquals(4, s.ticketMaxPerMember("a"));
        assertEquals(1, s.ticketMaxPerMember("b"));
    }
}
