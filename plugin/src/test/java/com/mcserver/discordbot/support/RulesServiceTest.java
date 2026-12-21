package com.mcserver.discordbot.support;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.Test;

class RulesServiceTest {

    private final MemoryAccess store = new MemoryAccess();
    private final RulesService svc = new RulesService(store);

    @Test
    void noRulesYetSaysSoAndMakesNoPage() {
        RulesService.Page page = svc.page("g", null);
        assertFalse(page.ok());
        assertEquals("This server has no rules yet.", page.error());
    }

    @Test
    void addNumbersTheRulesAndStoresOnePerLine() {
        assertEquals("Added rule 1.", svc.add("g", "Be kind").message());
        assertEquals("Added rule 2.", svc.add("g", "  No griefing ").message());
        assertEquals("Be kind\nNo griefing", store.get("g", "rules-text"));
        assertEquals("**1.** Be kind\n\n**2.** No griefing", svc.page("g", null).text());
    }

    @Test
    void aRefusedChangeLeavesTheStoredRulesExactlyAsTheyWere() {
        svc.add("g", "Be kind");
        String before = store.get("g", "rules-text");
        assertFalse(svc.add("g", "be KIND").ok(), "a repeat");
        assertFalse(svc.add("g", "x".repeat(301)).ok(), "too long");
        assertFalse(svc.add("g", "   ").ok(), "empty");
        assertFalse(svc.edit("g", "9", "new").ok(), "no such rule");
        assertFalse(svc.remove("g", "9").ok(), "no such rule");
        assertEquals(before, store.get("g", "rules-text"));
    }

    @Test
    void editAndRemoveUseTheRuleNumber() {
        svc.add("g", "one");
        svc.add("g", "two");
        svc.add("g", "three");
        assertEquals("Updated rule 2.", svc.edit("g", "2", "TWO").message());
        assertEquals(List.of("one", "TWO", "three"), svc.rules("g"));
        assertEquals("Removed rule 1. The rules after it moved up.", svc.remove("g", "1").message());
        assertEquals(List.of("TWO", "three"), svc.rules("g"));
        assertEquals("Removed rule 2.", svc.remove("g", "2").message());
    }

    @Test
    void aMissingOrJunkNumberIsExplainedNotGuessed() {
        svc.add("g", "one");
        assertTrue(svc.edit("g", null, "x").message().contains("rule number"));
        assertTrue(svc.edit("g", "two", "x").message().contains("rule number"));
        assertTrue(svc.remove("g", "-1").message().contains("rule number"));
        assertTrue(svc.remove("g", "1234").message().contains("rule number"));
    }

    @Test
    void removingTheLastRuleDeletesTheKeyInsteadOfStoringNothing() {
        svc.add("g", "only");
        assertTrue(svc.remove("g", "1").ok());
        assertNull(store.get("g", "rules-text"));
        assertEquals("This server has no rules yet.", svc.page("g", null).error());
    }

    @Test
    void setReplacesEveryRuleAndRefusesAllOrNothing() {
        svc.add("g", "old");
        assertEquals("Saved 3 rules.", svc.set("g", "Be kind | No griefing | 3. No spam").message());
        assertEquals(List.of("Be kind", "No griefing", "No spam"), svc.rules("g"));
        RulesService.Result bad = svc.set("g", "fine | fine | " + "y".repeat(400));
        assertFalse(bad.ok());
        assertTrue(bad.message().startsWith("Nothing was saved."));
        assertEquals(List.of("Be kind", "No griefing", "No spam"), svc.rules("g"), "the old rules are untouched");
        assertFalse(svc.set("g", "  |  ").ok(), "no rules at all is refused");
        assertEquals("Saved 1 rule.", svc.set("g", "One rule").message());
    }

    @Test
    void manyProblemsAreShownThreeAtATime() {
        String raw = "a | a | a | a | a | a";
        RulesService.Result r = svc.set("g", raw);
        assertFalse(r.ok());
        assertTrue(r.message().contains("(and 2 more)"), r.message());
    }

    @Test
    void longRulesMakeSeveralPagesAndAPageIsPickedByNumber() {
        for (int i = 0; i < 20; i++) svc.add("g", "r" + i + " " + "x".repeat(285));
        RulesService.Page first = svc.page("g", null);
        assertTrue(first.ok());
        assertEquals(1, first.number());
        assertTrue(first.total() >= 2);
        assertEquals(2, svc.page("g", "2").number());
        RulesService.Page missing = svc.page("g", "99");
        assertFalse(missing.ok());
        assertTrue(missing.error().contains("1 to " + first.total()));
        assertFalse(svc.page("g", "zero").ok());
    }

    @Test
    void oneShortPageSaysThereIsOnlyOne() {
        svc.add("g", "one");
        assertEquals("There is only one page of rules.", svc.page("g", "2").error());
    }

    @Test
    void rulesAreKeptPerServer() {
        svc.add("a", "A rule");
        assertEquals(List.of(), svc.rules("b"));
    }

    @Test
    void theRulesChannelIsReadFromTheWizardKeyAndAnInvalidIdIsIgnored() {
        assertEquals("", svc.rulesChannelId("g"));
        store.set("g", "rules.channel-id", " 123456789012345678 ");
        assertEquals("123456789012345678", svc.rulesChannelId("g"));
        store.set("g", "rules.channel-id", "junk");
        assertEquals("", svc.rulesChannelId("g"));
    }
}
