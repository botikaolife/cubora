package com.mcserver.discordbot.support;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class SupportAdminTest {

    private final MemoryAccess store = new MemoryAccess();
    private final SupportAdmin admin = new SupportAdmin(store, new SupportSettings(store::get));

    @Test
    void statusShowsTheDefaultsWhenNothingIsSet() {
        String s = admin.apply("g", "status", null, null).message();
        assertTrue(s.contains("posted where the command is used"));
        assertTrue(s.contains("cooldown 60 s") && s.contains("cooldown 30 s"));
        assertTrue(s.contains("up to 1 open per member"));
    }

    @Test
    void aMissingActionMeansStatus() {
        assertEquals(admin.status("g"), admin.apply("g", null, null, null).message());
    }

    @Test
    void aChangeIsStoredAndTheSettingsReaderSeesIt() {
        assertEquals("The suggestion cooldown is now 120.", admin.apply("g", "suggestion-cooldown", null, "120").message());
        assertEquals("The report cooldown is now 0.", admin.apply("g", "report-cooldown", null, "0").message());
        assertEquals("The ticket limit is now 3.", admin.apply("g", "ticket-limit", null, "3").message());
        SupportSettings read = new SupportSettings(store::get);
        assertEquals(120, read.suggestionCooldown("g"));
        assertEquals(0, read.reportCooldown("g"));
        assertEquals(3, read.ticketMaxPerMember("g"));
        assertTrue(admin.status("g").contains("cooldown off"), "zero reads as off");
    }

    @Test
    void outOfRangeAndJunkAreRefusedWithTheRangeAndNothingIsStored() {
        assertTrue(admin.apply("g", "suggestion-cooldown", null, "3601").message().contains("0 to 3600"));
        assertTrue(admin.apply("g", "ticket-limit", null, "0").message().contains("1 to 5"));
        assertTrue(admin.apply("g", "ticket-limit", null, "6").message().contains("1 to 5"));
        assertTrue(admin.apply("g", "report-cooldown", null, "soon").message().contains("not a whole number"));
        assertTrue(admin.apply("g", "report-cooldown", null, "-5").message().contains("not a whole number"));
        assertFalse(admin.apply("g", "report-cooldown", null, null).ok());
        assertTrue(store.values.isEmpty());
    }

    @Test
    void defaultPutsASettingBack() {
        admin.apply("g", "ticket-limit", null, "4");
        assertEquals("The ticket limit is back to its default: 1.", admin.apply("g", "ticket-limit", null, " DEFAULT ").message());
        assertNull(store.get("g", "ticket-max-per-member"));
    }

    @Test
    void theSuggestionChannelIsSetAndCleared() {
        assertFalse(admin.apply("g", "suggestion-channel", null, null).ok(), "a channel must be named");
        assertEquals("Suggestions are posted in <#123456789012345678>.",
                admin.apply("g", "suggestion-channel", "123456789012345678", "<#123456789012345678>").message());
        assertTrue(admin.status("g").contains("posted in <#123456789012345678>"));
        assertEquals("Suggestions are posted where the command is used.",
                admin.apply("g", "suggestion-channel", null, "default").message());
        assertNull(store.get("g", "suggestion-channel-id"));
    }

    @Test
    void anUnknownActionListsTheValidOnes() {
        RulesService.Result r = admin.apply("g", "frobnicate", null, null);
        assertFalse(r.ok());
        assertTrue(r.message().contains("ticket-limit"));
    }

    @Test
    void settingsAreKeptPerServer() {
        admin.apply("a", "ticket-limit", null, "5");
        assertTrue(admin.status("b").contains("up to 1 open"));
    }
}
