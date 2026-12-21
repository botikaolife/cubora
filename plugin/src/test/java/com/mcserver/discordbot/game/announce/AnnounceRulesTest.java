package com.mcserver.discordbot.game.announce;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.IntUnaryOperator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AnnounceRulesTest {

    private static Map<String, Object> section(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
        return m;
    }

    // ---- interval and mode

    @Test
    void intervalIsClampedToThirtySecondsAndOneDay() {
        assertEquals(300, AnnounceRules.intervalSeconds(300));
        assertEquals(30, AnnounceRules.intervalSeconds(0), "0 must not mean a flood");
        assertEquals(30, AnnounceRules.intervalSeconds(-5));
        assertEquals(30, AnnounceRules.intervalSeconds(29));
        assertEquals(30, AnnounceRules.intervalSeconds(30));
        assertEquals(86_400, AnnounceRules.intervalSeconds(86_400));
        assertEquals(86_400, AnnounceRules.intervalSeconds(86_401));
        assertEquals(86_400, AnnounceRules.intervalSeconds(Long.MAX_VALUE));
        assertTrue(AnnounceRules.DEFAULT_INTERVAL_SECONDS >= AnnounceRules.MIN_INTERVAL_SECONDS);
    }

    @Test
    void modeWordsIgnoreCaseAndUnknownOnesFallBackToOrderAndAreReported() {
        assertEquals(AnnounceMode.ORDER, AnnounceRules.parseMode(null).mode());
        assertNull(AnnounceRules.parseMode(null).unknown());
        assertEquals(AnnounceMode.RANDOM, AnnounceRules.parseMode(" Random ").mode());
        assertNull(AnnounceRules.parseMode("RANDOM").unknown());
        AnnounceRules.ModeRead bad = AnnounceRules.parseMode(" shuffle ");
        assertEquals(AnnounceMode.ORDER, bad.mode());
        assertEquals("shuffle", bad.unknown());
    }

    // ---- parsing

    @Test
    void aMissingListMeansNoMessagesAndAnEmptyOneToo() {
        assertTrue(AnnounceRules.parse(null).messages().isEmpty());
        assertTrue(AnnounceRules.parse(null).problems().isEmpty());
        assertTrue(AnnounceRules.parse(List.of()).messages().isEmpty());
    }

    @Test
    void aPlainTextIsAnAnnouncementForEveryone() {
        AnnounceRules.Parsed p = AnnounceRules.parse(List.of("Welcome to the server"));
        assertEquals(1, p.messages().size());
        Announcement a = p.messages().get(0);
        assertEquals("Welcome to the server", a.text());
        assertNull(a.permission());
        assertTrue(a.worlds().isEmpty());
        assertTrue(p.problems().isEmpty());
    }

    @Test
    void aSectionReadsTextPermissionAndWorldsAndLowerCasesThem() {
        AnnounceRules.Parsed p = AnnounceRules.parse(List.of(
                section("text", "VIP sale!", "permission", " Minecord.VIP ", "worlds", List.of("World", "Survival_Nether"))));
        assertTrue(p.problems().isEmpty(), p.problems().toString());
        Announcement a = p.messages().get(0);
        assertEquals("minecord.vip", a.permission());
        assertEquals(Set.of("world", "survival_nether"), a.worlds());
    }

    @Test
    void worldsMayBeASingleName() {
        Announcement a = AnnounceRules.parse(List.of(section("text", "hi", "worlds", "Spawn"))).messages().get(0);
        assertEquals(Set.of("spawn"), a.worlds());
    }

    @Test
    void keysAreReadWithoutCase() {
        Announcement a = AnnounceRules.parse(List.of(section("Text", "hi", "PERMISSION", "a.b"))).messages().get(0);
        assertEquals("hi", a.text());
        assertEquals("a.b", a.permission());
    }

    @Test
    void textIsCleanedOfSectionSignsAndControlCharacters() {
        assertEquals("&cred text", AnnounceRules.cleanText("§cred   text"), "a legacy code becomes an & code");
        assertEquals("a b c", AnnounceRules.cleanText("a\n\tb\u0007  c"));
        assertEquals("", AnnounceRules.cleanText(null));
        assertEquals("", AnnounceRules.cleanText(" \n "));
        assertEquals("a b c", AnnounceRules.parse(List.of("a\nb\tc")).messages().get(0).text());
        Announcement legacy = AnnounceRules.parse(List.of("§6Hi")).messages().get(0);
        assertEquals("&6Hi", legacy.text());
        assertEquals("§6Hi", AnnounceRules.colorize(legacy.text()), "and is coloured when it is sent");
        assertEquals("§6Hi", AnnounceRules.render(legacy, "p", 1, 1, "w"));
        assertFalse(AnnounceRules.render(Announcement.of("§§x"), "p", 1, 1, "w").contains("&&"));
    }

    @Test
    void aSkippedMessageIsNamedByItsNumberAndTheOthersStillCount() {
        AnnounceRules.Parsed p = AnnounceRules.parse(Arrays.asList(
                "first", "   ", section("text", "ok"), 42, section("permission", "x.y"), "last"));
        assertEquals(List.of("first", "ok", "last"), p.messages().stream().map(Announcement::text).toList());
        assertEquals(3, p.problems().size());
        assertTrue(p.problems().get(0).startsWith("Message 2 "), p.problems().get(0));
        assertTrue(p.problems().get(1).startsWith("Message 4 "), p.problems().get(1));
        assertTrue(p.problems().get(2).startsWith("Message 5 "), p.problems().get(2));
    }

    @Test
    void anUnknownKeySkipsTheMessageSoARestrictionIsNeverHalfRead() {
        AnnounceRules.Parsed p = AnnounceRules.parse(List.of(section("text", "staff only", "permisson", "minecord.staff")));
        assertTrue(p.messages().isEmpty());
        assertTrue(p.problems().get(0).contains("permisson"), p.problems().get(0));
    }

    @Test
    void aRepeatedKeyAfterLowerCasingSkipsTheMessage() {
        AnnounceRules.Parsed p = AnnounceRules.parse(List.of(section("text", "a", "TEXT", "b")));
        assertTrue(p.messages().isEmpty());
        assertTrue(p.problems().get(0).contains("twice"), p.problems().get(0));
    }

    @Test
    void wrongTypesAreRefusedNotConverted() {
        assertTrue(AnnounceRules.parse(List.of(section("text", 123))).messages().isEmpty());
        assertTrue(AnnounceRules.parse(List.of(section("text", true))).messages().isEmpty());
        assertTrue(AnnounceRules.parse(List.of(section("text", "x", "permission", 5))).messages().isEmpty());
        assertTrue(AnnounceRules.parse(List.of(section("text", "x", "worlds", 5))).messages().isEmpty());
        assertTrue(AnnounceRules.parse(List.of(section("text", "x", "worlds", List.of(1)))).messages().isEmpty());
        assertTrue(AnnounceRules.parse(List.of(section("text", "x", "worlds", Arrays.asList("a", null)))).messages().isEmpty());
    }

    @Test
    void aBlankOrBadPermissionSkipsTheMessageInsteadOfShowingItToEveryone() {
        for (Object bad : new Object[]{"", "   ", null, "has space", "bad/node"}) {
            Map<String, Object> m = section("text", "secret", "permission", bad);
            AnnounceRules.Parsed p = AnnounceRules.parse(List.of(m));
            assertTrue(p.messages().isEmpty(), "permission " + bad);
            assertEquals(1, p.problems().size());
        }
    }

    @Test
    void anEmptyOrBadWorldListSkipsTheMessage() {
        AnnounceRules.Parsed empty = AnnounceRules.parse(List.of(section("text", "x", "worlds", List.of())));
        assertTrue(empty.messages().isEmpty());
        assertTrue(empty.problems().get(0).contains("nobody"), empty.problems().get(0));
        assertTrue(AnnounceRules.parse(List.of(section("text", "x", "worlds", List.of("my world")))).messages().isEmpty());
        assertTrue(AnnounceRules.parse(List.of(section("text", "x", "worlds", List.of("")))).messages().isEmpty());
        assertTrue(AnnounceRules.parse(List.of(section("text", "x", "worlds", "a".repeat(65)))).messages().isEmpty());
    }

    @Test
    void aTooLongTextIsRefusedNotCut() {
        String ok = "a".repeat(AnnounceRules.MAX_TEXT);
        assertEquals(1, AnnounceRules.parse(List.of(ok)).messages().size());
        AnnounceRules.Parsed p = AnnounceRules.parse(List.of(ok + "b"));
        assertTrue(p.messages().isEmpty());
        assertTrue(p.problems().get(0).contains(Integer.toString(AnnounceRules.MAX_TEXT + 1)), p.problems().get(0));
    }

    @Test
    void theLengthLimitCountsTheCleanedTextNotTheRawOne() {
        String padded = "a" + " ".repeat(500) + "b";
        assertEquals(1, AnnounceRules.parse(List.of(padded)).messages().size());
    }

    @Test
    void onlyTheFirstFiftyMessagesAreUsedAndTheRestIsReportedOnce() {
        List<String> many = new ArrayList<>();
        for (int i = 0; i < 53; i++) many.add("m" + i);
        AnnounceRules.Parsed p = AnnounceRules.parse(many);
        assertEquals(50, p.messages().size());
        assertEquals("m49", p.messages().get(49).text());
        assertEquals(1, p.problems().size());
    }

    @Test
    void anUnknownPlaceholderKeepsTheMessageAndNamesTheTypo() {
        AnnounceRules.Parsed p = AnnounceRules.parse(List.of("Hi %playr%, %player% and %playr% again, 100% sure, 5% or 6%"));
        assertEquals(1, p.messages().size());
        assertEquals(1, p.problems().size());
        assertTrue(p.problems().get(0).contains("%playr%"), p.problems().get(0));
        assertEquals(List.of("playr"), AnnounceRules.unknownPlaceholders("Hi %playr%, %PLAYER% and %playr%"));
        assertTrue(AnnounceRules.unknownPlaceholders("100% sure, 5% or 6%").isEmpty());
        assertTrue(AnnounceRules.unknownPlaceholders(null).isEmpty());
    }

    @Test
    void theAnnouncementRecordRefusesWhatTheParserWouldSkip() {
        assertThrows(IllegalArgumentException.class, () -> Announcement.of(" "));
        assertThrows(IllegalArgumentException.class, () -> Announcement.of("a".repeat(AnnounceRules.MAX_TEXT + 1)));
        assertThrows(IllegalArgumentException.class, () -> new Announcement("x", " ", Set.of()));
        assertTrue(new Announcement("x", null, null).worlds().isEmpty());
    }

    // ---- colours and placeholders

    @Test
    void colorizeTurnsAmpersandCodesIntoSectionCodesAndKeepsTheRest() {
        assertEquals("§aGreen §lbold§r", AnnounceRules.colorize("&aGreen &lbold&r"));
        assertEquals("§cRed", AnnounceRules.colorize("&CRed"), "upper case code is accepted and lowered");
        assertEquals("R&xD &z &", AnnounceRules.colorize("R&xD &z &"), "not a code, left as written");
        assertEquals("Tom & Jerry", AnnounceRules.colorize("Tom & Jerry"));
        assertEquals("a & b &a", AnnounceRules.colorize("a && b &&a"), "&& is a literal &");
        assertEquals("", AnnounceRules.colorize(null));
        for (char c : "0123456789abcdefklmnor".toCharArray()) {
            assertEquals("§" + c, AnnounceRules.colorize("&" + c));
        }
    }

    @Test
    void renderFillsEveryPlaceholderOnceAndLeavesUnknownOnes() {
        Announcement a = Announcement.of("&6Hi %player%! %online%/%max% in %world%. %nope% %PLAYER%");
        assertEquals("§6Hi Steve! 3/20 in nether. %nope% Steve", AnnounceRules.render(a, "Steve", 3, 20, "nether"));
    }

    @Test
    void renderNeverReplacesAValueThatLooksLikeAPlaceholder() {
        Announcement a = Announcement.of("%world% / %player%");
        assertEquals("%player% / Bob", AnnounceRules.render(a, "Bob", 1, 1, "%player%"));
        assertEquals("a$1b\\ / Bob", AnnounceRules.render(a, "Bob", 1, 1, "a$1b\\"), "regex characters in a value are literal");
    }

    @Test
    void renderHandlesNullsAndNegativeCounts() {
        Announcement a = Announcement.of("[%player%][%world%][%online%][%max%]");
        assertEquals("[][][0][0]", AnnounceRules.render(a, null, -1, -2, null));
    }

    @Test
    void colourCodesInAValueAreNotInterpreted() {
        Announcement a = Announcement.of("Hi %player%");
        assertEquals("Hi &aX", AnnounceRules.render(a, "&aX", 1, 1, "w"), "colorize runs on the template, before values go in");
    }

    // ---- visibility

    @Test
    void canSeeChecksWorldAndPermission() {
        Announcement open = Announcement.of("x");
        Announcement vip = new Announcement("x", "minecord.vip", Set.of());
        Announcement nether = new Announcement("x", null, Set.of("nether"));
        Announcement both = new Announcement("x", "minecord.vip", Set.of("nether"));
        java.util.function.Predicate<String> holds = "minecord.vip"::equals;
        java.util.function.Predicate<String> none = n -> false;

        assertTrue(AnnounceRules.canSee(open, "anything", none));
        assertTrue(AnnounceRules.canSee(open, null, null));
        assertTrue(AnnounceRules.canSee(vip, "w", holds));
        assertFalse(AnnounceRules.canSee(vip, "w", none));
        assertFalse(AnnounceRules.canSee(vip, "w", null), "no permission check means no permission");
        assertTrue(AnnounceRules.canSee(nether, "Nether", none), "world names are compared without case");
        assertFalse(AnnounceRules.canSee(nether, "world", none));
        assertFalse(AnnounceRules.canSee(nether, null, none));
        assertTrue(AnnounceRules.canSee(both, "nether", holds));
        assertFalse(AnnounceRules.canSee(both, "nether", none));
        assertFalse(AnnounceRules.canSee(both, "world", holds));
    }

    // ---- rotation

    @Test
    void orderModeWalksTheListAndWraps() {
        IntUnaryOperator never = n -> { throw new AssertionError("order mode must not use the random source"); };
        assertEquals(0, AnnounceRules.nextIndex(3, -1, AnnounceMode.ORDER, never));
        assertEquals(1, AnnounceRules.nextIndex(3, 0, AnnounceMode.ORDER, never));
        assertEquals(2, AnnounceRules.nextIndex(3, 1, AnnounceMode.ORDER, never));
        assertEquals(0, AnnounceRules.nextIndex(3, 2, AnnounceMode.ORDER, never));
    }

    @Test
    void aListThatShrankAfterAReloadStartsAgainInsteadOfFailing() {
        IntUnaryOperator never = n -> 0;
        assertEquals(0, AnnounceRules.nextIndex(2, 5, AnnounceMode.ORDER, never));
        for (int last : new int[]{-7, -8, -100, 99, Integer.MAX_VALUE - 1}) {
            int v = AnnounceRules.nextIndex(2, last, AnnounceMode.ORDER, never);
            assertTrue(v == 0 || v == 1, "last " + last + " gave " + v);
        }
    }

    @Test
    void noMessagesGivesMinusOneAndOneMessageGivesZeroInEveryMode() {
        IntUnaryOperator r = n -> 0;
        for (AnnounceMode mode : AnnounceMode.values()) {
            assertEquals(-1, AnnounceRules.nextIndex(0, -1, mode, r));
            assertEquals(-1, AnnounceRules.nextIndex(-3, 0, mode, r));
            assertEquals(0, AnnounceRules.nextIndex(1, -1, mode, r));
            assertEquals(0, AnnounceRules.nextIndex(1, 0, mode, r));
        }
    }

    @Test
    void randomModeNeverRepeatsTheLastMessageAndReachesAllOthers() {
        for (int c = 2; c <= 6; c++) {
            final int count = c;
            for (int last = 0; last < count; last++) {
                Set<Integer> seen = new java.util.TreeSet<>();
                for (int roll = 0; roll < count - 1; roll++) {
                    final int fixed = roll;
                    int next = AnnounceRules.nextIndex(count, last, AnnounceMode.RANDOM, bound -> {
                        assertEquals(count - 1, bound, "one slot is taken out for the last message");
                        return fixed;
                    });
                    assertTrue(next >= 0 && next < count);
                    assertTrue(next != last, "count " + count + " last " + last + " roll " + roll);
                    seen.add(next);
                }
                assertEquals(count - 1, seen.size(), "every other message is reachable");
            }
        }
    }

    @Test
    void randomModeBeforeTheFirstMessageUsesTheWholeList() {
        assertEquals(2, AnnounceRules.nextIndex(4, -1, AnnounceMode.RANDOM, bound -> {
            assertEquals(4, bound);
            return 2;
        }));
    }

    @Test
    void aMisbehavingRandomSourceCannotGiveAnIndexOutOfRange() {
        assertEquals(2, AnnounceRules.nextIndex(3, -1, AnnounceMode.RANDOM, n -> 99));
        assertEquals(0, AnnounceRules.nextIndex(3, -1, AnnounceMode.RANDOM, n -> -4));
        int fromLast = AnnounceRules.nextIndex(3, 1, AnnounceMode.RANDOM, n -> 99);
        assertTrue(fromLast == 0 || fromLast == 2);
    }

    // ---- picking with an audience

    private static List<Announcement> three() {
        return List.of(Announcement.of("a"), new Announcement("b", "p.b", Set.of()), Announcement.of("c"));
    }

    @Test
    void pickReturnsTheNextMessageWhenSomeoneCanSeeIt() {
        assertEquals(1, AnnounceRules.pick(three(), 0, AnnounceMode.ORDER, n -> 0, a -> true));
    }

    @Test
    void pickSkipsAMessageNobodyCanSeeAndTakesTheNextOneThatHasAnAudience() {
        assertEquals(2, AnnounceRules.pick(three(), 0, AnnounceMode.ORDER, n -> 0, a -> !a.text().equals("b")));
        assertEquals(0, AnnounceRules.pick(three(), 1, AnnounceMode.ORDER, n -> 0, a -> !a.text().equals("c")),
                "wraps past the end");
    }

    @Test
    void pickGivesMinusOneWhenNoMessageHasAnAudienceOrThereAreNone() {
        assertEquals(-1, AnnounceRules.pick(three(), 0, AnnounceMode.ORDER, n -> 0, a -> false));
        assertEquals(-1, AnnounceRules.pick(List.of(), -1, AnnounceMode.ORDER, n -> 0, a -> true));
        assertEquals(-1, AnnounceRules.pick(null, -1, AnnounceMode.RANDOM, n -> 0, a -> true));
    }

    @Test
    void pickWithTheOnlyVisibleMessageBeingTheLastOneSendsItAgain() {
        assertEquals(0, AnnounceRules.pick(three(), 0, AnnounceMode.RANDOM, n -> 0, a -> a.text().equals("a")),
                "a repeat is better than silence when nothing else has an audience");
    }

    @Test
    void pickChecksEachMessageAtMostOnceInOneLap() {
        int[] calls = {0};
        assertEquals(-1, AnnounceRules.pick(three(), -1, AnnounceMode.ORDER, n -> 0, a -> {
            calls[0]++;
            return false;
        }));
        assertEquals(3, calls[0]);
    }
}
