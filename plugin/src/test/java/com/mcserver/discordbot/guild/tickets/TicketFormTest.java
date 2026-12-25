package com.mcserver.discordbot.guild.tickets;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TicketFormTest {

    @Test
    void supportAsksWhatIsNeeded() {
        List<TicketForm.Field> fields = TicketForm.fields("Help", List.of());
        assertEquals(1, fields.size());
        assertEquals("What do you need help with?", fields.get(0).label());
    }

    @Test
    void aReportAsksNameWhyAndProof() {
        List<TicketForm.Field> fields = TicketForm.fields("Report a player", List.of("Something else?"));
        assertEquals(3, fields.size());
        assertTrue(fields.get(0).required() && fields.get(1).required());
        assertFalse(fields.get(2).required());
        for (TicketForm.Field f : fields) assertTrue(f.label().length() <= TicketForm.MAX_LABEL, f.label());
    }

    @Test
    void answersCannotMentionOrFormatButLinksStay() {
        String text = TicketForm.answers(List.of("Why?"), List.of("@everyone <@123> **bold** https://x.org/a_b_c\n> quote"));
        assertFalse(text.contains("@everyone") || text.contains("<@123>"), text);
        assertTrue(text.contains("\\*\\*bold"), text);
        assertTrue(text.contains("https://x.org/a_b_c"), text);
        assertTrue(text.contains("\n\\> quote"), text);
    }
}
