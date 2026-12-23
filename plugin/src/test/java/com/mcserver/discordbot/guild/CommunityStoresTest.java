package com.mcserver.discordbot.guild;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.guild.apps.ApplicationStore;
import com.mcserver.discordbot.guild.cases.CaseNotes;
import com.mcserver.discordbot.guild.events.EventStore;
import com.mcserver.discordbot.guild.giveaway.GiveawayStore;
import com.mcserver.discordbot.guild.profile.ProfileStore;
import com.mcserver.discordbot.guild.roles.RoleMenu;
import com.mcserver.discordbot.guild.roles.RoleMenuStore;
import com.mcserver.discordbot.guild.suggest.SuggestionStore;
import com.mcserver.discordbot.guild.tickets.TicketStore;
import com.mcserver.discordbot.util.ModerationStore;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CommunityStoresTest {

    @Test
    void ticketsClaimCloseAndRateOnlyOnce() {
        try (Database db = Database.openInMemory()) {
            TicketStore s = new TicketStore(db);
            long id = s.create("g", "c1", "owner", "Support", "answers", 100);
            assertTrue(s.byChannel("c1").open());
            assertTrue(s.claim(id, "staff1"));
            assertFalse(s.claim(id, "staff2"), "the first claim wins");
            assertEquals("staff1", s.byId(id).claimedBy());
            assertFalse(s.rate(id, "owner", 5), "an open ticket can't be rated");
            assertTrue(s.close(id, "staff1", "transcript", 200));
            assertFalse(s.close(id, "owner", "again", 201), "a second close press does nothing");
            assertEquals("transcript", s.transcript("g", id));
            assertNull(s.transcript("other", id), "another server can't read it");
            assertFalse(s.rate(id, "stranger", 5), "only the opener rates");
            assertTrue(s.rate(id, "owner", 4));
            assertFalse(s.rate(id, "owner", 1), "rated once");
            TicketStore.Stats st = s.stats("g");
            assertEquals(0, st.open());
            assertEquals(1, st.closed());
            assertEquals(4.0, st.averageRating());
            assertEquals(List.of("g"), s.guildsWithTranscripts());
            assertEquals(0, s.dropTranscripts("g", 150), "closed after the cutoff: kept");
            assertEquals(1, s.dropTranscripts("g", 300));
            assertNull(s.transcript("g", id));
            assertEquals(4, s.byId(id).rating(), "the ticket row stays");
        }
    }

    @Test
    void giveawaysToggleEntriesAndEndOnce() {
        try (Database db = Database.openInMemory()) {
            GiveawayStore s = new GiveawayStore(db);
            long id = s.create("g", "c", "host", "Kit", 1, null, false, 1000);
            assertTrue(s.toggleEntry(id, "a"));
            assertTrue(s.toggleEntry(id, "b"));
            assertFalse(s.toggleEntry(id, "a"), "pressing again leaves");
            assertEquals(List.of("b"), s.entries(id));
            assertTrue(s.due(999).isEmpty());
            assertEquals(1, s.due(1000).size());
            assertTrue(s.end(id, "b"));
            assertFalse(s.end(id, "b"), "ended once");
            assertFalse(s.cancel(id));
            assertTrue(s.due(2000).isEmpty());
            assertEquals("b", s.find("g", id).winnerIds());
            assertNull(s.find("other", id));
        }
    }

    @Test
    void suggestionsEventsAndApplications() {
        try (Database db = Database.openInMemory()) {
            SuggestionStore sug = new SuggestionStore(db);
            long sid = sug.create("g", "c", "m", "author", "Add /back");
            sug.decide(sid, SuggestionStore.Status.APPROVED, "staff", "soon");
            assertEquals(SuggestionStore.Status.APPROVED, sug.find("g", sid).status());
            assertEquals(1, sug.withStatus("g", SuggestionStore.Status.APPROVED, 5).size());

            EventStore ev = new EventStore(db);
            long eid = ev.create("g", "c", "host", "Build contest", "", 10_000);
            ev.rsvp(eid, "a", EventStore.Answer.GOING);
            ev.rsvp(eid, "b", EventStore.Answer.GOING);
            ev.rsvp(eid, "a", EventStore.Answer.NO);
            Map<EventStore.Answer, Integer> counts = ev.counts(eid);
            assertEquals(1, counts.get(EventStore.Answer.GOING));
            assertEquals(1, counts.get(EventStore.Answer.NO));
            assertEquals(0, counts.get(EventStore.Answer.MAYBE));
            assertTrue(ev.dueReminders(9_000, 900).isEmpty());
            assertEquals(1, ev.dueReminders(9_200, 900).size());
            assertTrue(ev.markReminded(eid));
            assertFalse(ev.markReminded(eid), "reminded once");
            assertEquals(1, ev.upcoming("g", 9_000).size());
            assertTrue(ev.cancel(eid));
            assertTrue(ev.upcoming("g", 9_000).isEmpty());

            ApplicationStore apps = new ApplicationStore(db);
            long aid = apps.create("g", "u", "staff", "answers");
            assertTrue(apps.hasOpen("g", "u", "staff"));
            assertFalse(apps.hasOpen("g", "u", "builder"));
            assertTrue(apps.decide(aid, ApplicationStore.Status.PENDING, ApplicationStore.Status.INTERVIEW, "r", ""));
            assertFalse(apps.decide(aid, ApplicationStore.Status.PENDING, ApplicationStore.Status.DENIED, "r2", ""),
                    "a second reviewer working from the old state loses");
            assertTrue(apps.decide(aid, ApplicationStore.Status.INTERVIEW, ApplicationStore.Status.ACCEPTED, "r", "welcome"));
            assertFalse(apps.hasOpen("g", "u", "staff"));
            assertEquals("welcome", apps.find("g", aid).reason());
        }
    }

    @Test
    void roleMenusProfilesCasesAndAudit() {
        try (Database db = Database.openInMemory()) {
            RoleMenuStore menus = new RoleMenuStore(db);
            long mid = menus.create("g", "Colours", true);
            menus.setRoles("g", mid, Map.of("111111111111111111", "Red"));
            RoleMenu m = menus.find("g", mid);
            assertTrue(m.exclusive());
            assertEquals("Red", m.roles().get("111111111111111111"));
            assertNull(menus.find("other", mid));
            assertTrue(menus.delete("g", mid));

            ProfileStore profiles = new ProfileStore(db);
            assertEquals(ProfileStore.Profile.EMPTY, profiles.get("g", "u"));
            profiles.setBio("g", "u", "hi @everyone");
            profiles.setShowMinecraft("g", "u", false);
            assertEquals("hi @ everyone", profiles.get("g", "u").bio());
            assertFalse(profiles.get("g", "u").showMinecraft());
            assertEquals(ProfileStore.MAX_BIO, ProfileStore.cleanBio("x".repeat(400)).length());

            ModerationStore mod = new ModerationStore(db);
            List<ModerationStore.Case> posted = new ArrayList<>();
            mod.onCase(posted::add);
            mod.addEntry("g", "u", "WARN", "spam", "mod");
            assertEquals(1, posted.size());
            long caseId = posted.get(0).id();
            assertEquals("spam", mod.getCase("g", caseId).reason());
            assertNull(mod.getCase("other", caseId));
            assertTrue(mod.updateReason("g", caseId, "spam in #general"));
            assertEquals("spam in #general", mod.recentCases("g", "u", 5).get(0).reason());
            CaseNotes notes = new CaseNotes(db);
            notes.add("g", caseId, "mod", "talked to them");
            assertEquals(1, notes.of("g", caseId).size());
            assertTrue(notes.of("other", caseId).isEmpty());

            DiscordAudit audit = new DiscordAudit(db);
            List<DiscordAudit.Entry> seen = new ArrayList<>();
            audit.onRecord(seen::add);
            audit.record("g", "actor", "ticket.claim", "#1", "x".repeat(600));
            assertEquals(500, seen.get(0).detail().length());
            assertEquals("ticket.claim", audit.recent("g", 5).get(0).action());
            assertTrue(audit.recent("other", 5).isEmpty());
            audit.onRecord(e -> { throw new IllegalStateException("log channel down"); });
            assertNotNull(audit.record("g", "actor", "x", "", ""), "a failing log post never loses the row");
        }
    }
}
