package com.mcserver.discordbot.modcmd;

import static org.junit.jupiter.api.Assertions.*;
import com.mcserver.discordbot.modcmd.ModHistoryView.Entry;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class ModHistoryViewTest {
    private static Entry e(int i, String reason) {
        return new Entry("WARN", reason, "mod" + i, "2026-12-1" + (i % 10) + "T10:00:00Z");
    }
    private static List<Entry> many(int n, String reason) {
        List<Entry> l = new ArrayList<>();
        for (int i = 1; i <= n; i++) l.add(e(i, reason));
        return l;
    }

    @Test void worstCaseFitsAnEmbedDescription() {
        List<Entry> l = new ArrayList<>();
        for (int i = 0; i < 40; i++) l.add(new Entry("MASSBAN".repeat(10), "r".repeat(1000), "m".repeat(200), "d".repeat(100)));
        assertTrue(ModHistoryView.lines(l, true).length() <= 4096);
        assertTrue(ModHistoryView.lines(l, false).length() <= 4096);
    }
    @Test void fifteenRowsAreShownNewestAndNumberedByRealPosition() {
        String s = ModHistoryView.lines(many(20, "spam"), false);
        assertTrue(s.contains("**20.**"));
        assertTrue(s.contains("**6.**"));
        assertFalse(s.contains("**5.**"));
        assertTrue(s.startsWith("*\u20265 earlier entries hidden*"));
    }
    @Test void singularHiddenWording() {
        assertTrue(ModHistoryView.lines(many(16, "x"), true).startsWith("*\u20261 earlier entry hidden*"));
    }
    @Test void aLongReasonIsClippedAndANewlineFlattened() {
        String s = ModHistoryView.lines(List.of(e(1, "a\nb" + "z".repeat(400))), true);
        assertFalse(s.substring(0, s.length() - 1).contains("\n"));
        assertTrue(s.contains("\u2026"));
    }
    @Test void theConstantsKeepTheWorstCaseUnderTheEmbedLimit() {
        assertTrue(ModHistoryView.ROWS * ModHistoryView.MAX_LINE + 100 < 4096);
        List<Entry> l = new ArrayList<>();
        for (int i = 0; i < 15; i++) l.add(new Entry("T".repeat(20), "r".repeat(150), "m".repeat(40), "d".repeat(20)));
        String s = ModHistoryView.lines(l, true);
        assertTrue(s.lines().allMatch(x -> x.length() <= ModHistoryView.MAX_LINE), "a line is longer than MAX_LINE");
        assertEquals(15, countRows(s));
    }
    @Test void typeFormAndDay() {
        String s = ModHistoryView.lines(List.of(new Entry("BAN", "bye", "Ann", "2026-12-16T20:23:11.123Z")), true);
        assertEquals("**[BAN]** bye \u2014 by Ann (2026-12-16)\n", s);
    }
    @Test void emptyEntryFieldsShowADash() {
        assertTrue(ModHistoryView.lines(List.of(new Entry("WARN", " ", null, null)), false).contains("**1.** - \u2014 by - (-)"));
    }
    @Test void emptyListIsEmptyText() { assertEquals("", ModHistoryView.lines(List.of(), true)); }

    private static int countRows(String s) { return (int) s.lines().filter(x -> x.startsWith("**")).count(); }
    private static int hidden(String s) {
        var m = java.util.regex.Pattern.compile("^\\*\u2026(\\d+) earlier").matcher(s);
        return m.find() ? Integer.parseInt(m.group(1)) : 0;
    }
}
