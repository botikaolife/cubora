package com.mcserver.discordbot.support;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class RulesDocTest {

    @Test
    void parseDropsNumbersAndBulletsAndBlankLines() {
        var p = RulesDoc.parse("1. Be kind\n2) No griefing\n\n- No spam\n\u2022 English only\n  * Respect staff  \nPlain rule");
        assertEquals(List.of("Be kind", "No griefing", "No spam", "English only", "Respect staff", "Plain rule"), p.rules());
        assertTrue(p.problems().isEmpty());
    }

    @Test
    void aRuleThatStartsWithANumberInTheTextIsKept() {
        assertEquals(List.of("24/7 chat rules apply", "3 strikes and you are out"),
                RulesDoc.parse("24/7 chat rules apply\n3 strikes and you are out").rules());
    }

    @Test
    void nullAndEmptyGiveNoRules() {
        assertTrue(RulesDoc.parse(null).rules().isEmpty());
        assertTrue(RulesDoc.parse("\n \n").rules().isEmpty());
    }

    @Test
    void aTooLongRuleIsRefusedByItsNumberNotCut() {
        var p = RulesDoc.parse("Short\n" + "x".repeat(301) + "\nAlso short");
        assertEquals(List.of("Short", "Also short"), p.rules());
        assertEquals(1, p.problems().size());
        assertTrue(p.problems().get(0).startsWith("Rule 2:") && p.problems().get(0).contains("301"), p.problems().get(0));
        assertTrue(RulesDoc.parse("x".repeat(300)).problems().isEmpty());
    }

    @Test
    void repeatsAreRefusedIgnoringCase() {
        var p = RulesDoc.parse("No spam\nno SPAM\nBe kind");
        assertEquals(List.of("No spam", "Be kind"), p.rules());
        assertEquals("Rule 2: it repeats an earlier rule.", p.problems().get(0));
    }

    @Test
    void morethan25RulesKeepsTheFirst25AndSaysSo() {
        StringBuilder sb = new StringBuilder();
        for (int i = 1; i <= 27; i++) sb.append("Rule text ").append(i).append('\n');
        var p = RulesDoc.parse(sb.toString());
        assertEquals(25, p.rules().size());
        assertEquals("Rule text 25", p.rules().get(24));
        assertEquals(2, p.problems().size());
        assertTrue(p.problems().get(0).startsWith("Rule 26:"));
    }

    @Test
    void storeAndParseRoundTrip() {
        List<String> rules = List.of("Be kind", "No griefing", "Respect staff");
        assertEquals(rules, RulesDoc.parse(RulesDoc.store(rules)).rules());
        assertEquals("", RulesDoc.store(List.of()));
    }

    @Test
    void addAppendsAndRefusesEmptyLongRepeatAndFull() {
        var a = RulesDoc.add(List.of("Be kind"), "  No spam ");
        assertTrue(a.ok());
        assertEquals(List.of("Be kind", "No spam"), a.rules());
        assertFalse(RulesDoc.add(List.of("Be kind"), " ").ok());
        assertFalse(RulesDoc.add(List.of("Be kind"), null).ok());
        assertFalse(RulesDoc.add(List.of("Be kind"), "BE KIND").ok());
        assertFalse(RulesDoc.add(List.of(), "x".repeat(301)).ok());
        List<String> full = new ArrayList<>();
        for (int i = 0; i < 25; i++) full.add("r" + i);
        var f = RulesDoc.add(full, "one more");
        assertFalse(f.ok());
        assertTrue(f.error().contains("25"));
        assertEquals(full, f.rules(), "a refused change leaves the list as it was");
    }

    @Test
    void editReplacesInPlaceAndMayKeepItsOwnText() {
        List<String> rules = List.of("Be kind", "No spam", "No griefing");
        assertEquals(List.of("Be kind", "No advertising", "No griefing"), RulesDoc.edit(rules, 2, "No advertising").rules());
        assertTrue(RulesDoc.edit(rules, 2, "no spam").ok(), "changing only the case of its own text is fine");
        var dup = RulesDoc.edit(rules, 2, "Be kind");
        assertFalse(dup.ok());
        assertEquals(rules, dup.rules());
    }

    @Test
    void editAndRemoveRefuseANumberOutsideTheList() {
        List<String> rules = List.of("Be kind", "No spam");
        assertEquals("There is no rule 3. Pick a number from 1 to 2.", RulesDoc.edit(rules, 3, "x").error());
        assertFalse(RulesDoc.edit(rules, 0, "x").ok());
        assertFalse(RulesDoc.remove(rules, -1).ok());
        assertEquals("There are no rules yet.", RulesDoc.remove(List.of(), 1).error());
    }

    @Test
    void removeMovesTheLaterRulesUp() {
        assertEquals(List.of("A", "C"), RulesDoc.remove(List.of("A", "B", "C"), 2).rules());
        assertEquals(List.of("B", "C"), RulesDoc.remove(List.of("A", "B", "C"), 1).rules());
        assertEquals(List.of("A", "B"), RulesDoc.remove(List.of("A", "B", "C"), 3).rules());
    }

    @Test
    void resultsCannotBeChangedByTheCaller() {
        var a = RulesDoc.add(List.of("A"), "B");
        assertThrows(UnsupportedOperationException.class, () -> a.rules().add("C"));
    }

    @Test
    void noRulesGiveNoPagesAndFewRulesGiveOne() {
        assertTrue(RulesDoc.pages(List.of()).isEmpty());
        List<String> pages = RulesDoc.pages(List.of("Be kind", "No spam"));
        assertEquals(List.of("**1.** Be kind\n\n**2.** No spam"), pages);
    }

    @Test
    void longListsSplitIntoPagesUnderTheLimitWithNumbersContinuing() {
        List<String> rules = new ArrayList<>();
        for (int i = 0; i < 25; i++) rules.add(("Rule " + i + " ").repeat(60).strip().substring(0, 299));
        List<String> pages = RulesDoc.pages(rules);
        assertTrue(pages.size() >= 2, "25 rules of ~300 characters cannot fit one embed");
        for (String page : pages) assertTrue(page.length() <= RulesDoc.PAGE_MAX, "page of " + page.length());
        String all = String.join("\n\n", pages);
        for (int i = 1; i <= 25; i++) assertTrue(all.contains("**" + i + ".** "), "missing rule " + i);
        assertTrue(pages.get(1).startsWith("**" + (pages.get(0).split("\n\n").length + 1) + ".**"));
        assertEquals(25, all.split("\n\n").length, "no rule was split or lost");
    }

    @Test
    void aNewPageNeverStartsWithABlankLine() {
        List<String> rules = new ArrayList<>();
        for (int i = 0; i < 25; i++) rules.add("y".repeat(299) + i % 10);
        for (String page : RulesDoc.pages(rules)) assertFalse(page.startsWith("\n") || page.endsWith("\n"));
    }
}
