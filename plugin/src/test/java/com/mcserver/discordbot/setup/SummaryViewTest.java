package com.mcserver.discordbot.setup;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class SummaryViewTest {

    private static List<String> items(int n, int length) {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < n; i++) out.add(("item " + i + " ").repeat(1) + "x".repeat(length));
        return out;
    }

    @Test
    void emptyListSaysNone() {
        assertEquals("None", SummaryView.lines(List.of()));
    }

    @Test
    void shortListIsShownWholeWithoutAMoreLine() {
        String text = SummaryView.lines(List.of("role Admin", "channel #rules"));
        assertEquals("• role Admin\n• channel #rules", text);
    }

    @Test
    void everyFieldStaysUnderDiscordsLimitForAnyInput() {
        for (int n : new int[] {1, 2, 5, 6, 7, 50, 500, 5000}) {
            for (int len : new int[] {1, 40, 149, 150, 151, 400, 3000}) {
                String text = SummaryView.lines(items(n, len));
                assertTrue(text.length() <= 1024, n + " items of " + len + " gave " + text.length());
                assertTrue(text.length() <= SummaryView.FIELD_MAX, "the \"and N more\" line is inside the budget too: " + text.length());
            }
        }
    }

    @Test
    void aCutListSaysHowManyItWouldNotShowAndTheCountAddsUp() {
        List<String> all = items(100, 60);
        String text = SummaryView.lines(all);
        long bullets = text.lines().filter(l -> l.startsWith("• ")).count();
        String last = text.lines().reduce((a, b) -> b).orElseThrow();
        assertTrue(last.startsWith("…and "), last);
        int left = Integer.parseInt(last.replaceAll("\\D", ""));
        assertEquals(all.size(), bullets + left, "shown plus left out is the whole list");
        assertTrue(bullets >= 1);
    }

    @Test
    void aLongLineIsCutWithAnEllipsisNotDropped() {
        String text = SummaryView.lines(List.of("y".repeat(1000)));
        assertEquals(2 + SummaryView.LINE_MAX, text.length());
        assertTrue(text.endsWith("…"));
    }

    @Test
    void lastItemThatFitsWholeIsShownWithoutAMoreLine() {
        List<String> all = items(5, 100);
        String text = SummaryView.lines(all);
        assertFalse(text.contains("more"), text);
        assertEquals(5, text.lines().count());
    }

    @Test
    void worstCaseWholeEmbedFitsDiscordsSixThousand() {
        List<String> big = items(500, 3000);
        List<SummaryView.Field> fields = SummaryView.fields(big, big, big, big, big);
        assertEquals(5, fields.size());
        int total = SummaryView.title(false, "T".repeat(5000)).length() + SummaryView.FOOTER.length();
        for (SummaryView.Field f : fields) {
            assertTrue(f.value().length() <= 1024, f.name() + " is " + f.value().length());
            assertTrue(f.name().length() <= 256);
            total += f.name().length() + f.value().length();
        }
        assertTrue(total <= 6000, "embed is " + total);
        assertTrue(SummaryView.title(false, "T".repeat(5000)).length() <= 256);
    }

    @Test
    void notTriedFieldIsShownOnlyWhenSomethingWasNotTriedAndIsAlsoBounded() {
        List<SummaryView.Field> none = SummaryView.fields(List.of("a"), List.of(), List.of(), List.of(), List.of());
        assertEquals(3, none.size());
        List<SummaryView.Field> some = SummaryView.fields(List.of("a"), List.of(), List.of(), List.of(), items(300, 500));
        assertEquals(4, some.size());
        SummaryView.Field notTried = some.get(3);
        assertEquals("Not tried (300)", notTried.name());
        assertTrue(notTried.value().length() <= 1024);
    }

    @Test
    void problemsFieldComesBeforeNotTriedAndCarriesTheCount() {
        List<SummaryView.Field> f = SummaryView.fields(List.of(), List.of(), List.of(), List.of("r: x"), List.of("c: y"));
        assertEquals("Problems (1)", f.get(3).name());
        assertEquals("Not tried (1)", f.get(4).name());
    }

    @Test
    void configuredSaysKeptWhenNothingWasConfigured() {
        List<SummaryView.Field> f = SummaryView.fields(List.of(), List.of(), List.of(), List.of(), List.of());
        assertEquals("Nothing new: your existing settings were kept.", f.get(2).value());
    }

    @Test
    void titleTellsCleanFromProblems() {
        assertTrue(SummaryView.title(true, "Survival").startsWith("✅ Setup complete"));
        assertTrue(SummaryView.title(false, "Survival").startsWith("⚠️ Setup finished with problems"));
        assertTrue(SummaryView.title(true, null).length() > 0);
    }

    @Test
    void stoppedCutsALongMessageAndNeverPrintsNull() {
        String text = SummaryView.stopped("e".repeat(10_000));
        assertTrue(text.length() < 4096);
        assertTrue(text.contains("…"));
        assertFalse(SummaryView.stopped(null).contains("null"));
        assertFalse(SummaryView.stopped("  ").contains("null"));
        assertTrue(SummaryView.stopped("boom").contains("boom"));
        assertTrue(SummaryView.stopped("boom").contains("only adds what's missing"));
    }

    @Test
    void channelNoticeHasCountsAndNoItemNames() {
        String text = SummaryView.fallbackNotice("<@123>", 12, 0, 0);
        assertTrue(text.startsWith("<@123> "));
        assertTrue(text.contains("12 created"));
        assertFalse(text.contains("failed"));
        assertFalse(text.contains("not tried"));
        String bad = SummaryView.fallbackNotice("<@123>", 3, 2, 4);
        assertTrue(bad.contains("3 created, 2 failed, 4 not tried"));
        assertTrue(bad.contains("/setup"));
        assertTrue(bad.length() < 2000);
    }
}
