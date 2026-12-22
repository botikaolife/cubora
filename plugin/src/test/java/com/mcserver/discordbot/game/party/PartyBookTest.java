package com.mcserver.discordbot.game.party;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mcserver.discordbot.game.party.PartyBook.Party;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PartyBookTest {

    private final UUID a = UUID.randomUUID();
    private final UUID b = UUID.randomUUID();
    private final UUID c = UUID.randomUUID();
    private final PartyBook book = new PartyBook();
    private final Party party = book.create(a, "A");

    {
        book.join(party, b, "B");
        book.join(party, c, "C");
    }

    @Test
    void whenTheLeaderGoesSomeoneOnlineLeads() {
        book.gone(b, 100);
        book.remove(party, a);
        assertTrue(party.leads(c), "B joined first but is offline");
        assertFalse(book.together(a, c));
        assertTrue(book.together(b, c));
        book.gone(c, 100);
        book.remove(party, c);
        assertTrue(party.leads(b));
    }

    @Test
    void anEmptyPartyIsGoneAndItsNumberIsNotUsedAgain() {
        book.remove(party, a);
        book.remove(party, b);
        book.remove(party, c);
        assertNull(book.byId(party.id));
        assertNull(book.of(c));
        assertNotEquals(party.id, book.create(a, "A").id);
    }

    @Test
    void aPlaceIsKeptForAWhile() {
        book.gone(b, 100);
        assertTrue(book.overdue(699, 600).isEmpty());
        assertEquals("B", book.overdue(700, 600).get(0).name());
        book.back(b, "Bee");
        assertTrue(book.overdue(9999, 600).isEmpty());
        assertEquals(b, party.named("bee"));
    }

    @Test
    void whoLeftWhileTheModuleWasOffIsNoticedWhenItStarts() {
        book.gone(a, 50);
        book.recheck(u -> u.equals(a), 100);
        assertEquals(2, book.overdue(700, 600).size());
        assertTrue(book.overdue(700, 600).stream().noneMatch(s -> s.uuid().equals(a)));
        book.disband(party);
        assertNull(book.of(a));
        assertTrue(book.overdue(9999, 1).isEmpty());
    }

    @Test
    void onlyAMemberCanLead() {
        book.lead(party, UUID.randomUUID());
        assertTrue(party.leads(a));
        book.lead(party, b);
        assertTrue(party.leads(b));
    }
}
