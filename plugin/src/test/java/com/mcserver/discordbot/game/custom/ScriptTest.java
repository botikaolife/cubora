package com.mcserver.discordbot.game.custom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mcserver.discordbot.game.progress.RewardSpec;
import java.time.LocalDateTime;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ScriptTest {

    private static final Trigger.Scope JOIN = Trigger.parse("join").scope();
    private static final Trigger.Scope DAILY = Trigger.parse("daily 18:00").scope();

    private static Step step(String line, Trigger.Scope scope) {
        return Step.parse(line, scope, "DIAMOND"::equals);
    }

    private static void refused(String line, Trigger.Scope scope) {
        assertThrows(IllegalArgumentException.class, () -> step(line, scope), line);
    }

    @Test
    void valuesCannotAddColoursPlaceholdersOrMarkdown() {
        Map<String, String> v = Map.of("player", "§cBob", "message", "{player} **hi** $1");
        assertEquals("§aHi cBob", Template.chat("&aHi {player}", v));
        assertEquals("{player} **hi** $1", Template.chat("{message}", v));
        assertFalse(Template.discord("{message}", v).contains("**hi**"));
        assertEquals("Tom & Jerry", Template.chat("Tom & Jerry", v));
    }

    @Test
    void consoleValuesMustBeOnePlainWord() {
        assertEquals("give Bob_1 diamond", Template.console("give {player} diamond", Map.of("player", "Bob_1")));
        for (String bad : new String[] {"@a", "Bob diamond 64", "", "x;y", "~", "\"a\"", "-x"}) {
            assertThrows(IllegalArgumentException.class, () -> Template.console("give {arg1} diamond", Map.of("arg1", bad)), bad);
        }
    }

    @Test
    void readsSteps() {
        assertEquals(RewardSpec.Type.ITEM, step("reward item diamond 3", JOIN).reward().type());
        assertEquals(90 * 60 / 90, step("wait 1m", JOIN).seconds());
        assertEquals("spawn", step("command /spawn", JOIN).text());
        assertTrue(step("console give {player} dirt", DAILY).perPlayer());
        assertFalse(step("console save-all", DAILY).perPlayer());
        for (String bad : new String[] {"dance", "message", "reward ITEM STONE 3", "wait 2h", "wait 0s", "bundle Two Words", "message {nobody}", "console say {args}", "command {player} hi", "sound Not A Sound"}) refused(bad, JOIN);
    }

    @Test
    void stepsKnowWhoTheyAreAbout() {
        refused("broadcast {player} is here", DAILY);
        assertNotNull(step("message Hi {player}", DAILY));
        Trigger.Scope quit = Trigger.parse("quit").scope();
        refused("message bye", quit);
        assertNotNull(step("broadcast {player} left", quit));
        refused("broadcast {reason}", JOIN);
        assertNotNull(step("staff {player} about {target}: {reason}", Trigger.parse("report").scope()));
    }

    @Test
    void readsTriggers() {
        assertEquals(36_000, Trigger.parse("playtime 10h").number());
        assertTrue(Trigger.parse("first-join").kind().once);
        assertTrue(Trigger.parse("rank-change vip").about("VIP"));
        assertFalse(Trigger.parse("rank-change vip").about("mvp"));
        assertTrue(Trigger.parse("event-start").about("boss"));
        for (String bad : new String[] {null, "", "sometimes", "level", "level x", "join now", "playtime 5", "chat", "schedule"}) {
            assertThrows(IllegalArgumentException.class, () -> Trigger.parse(bad), String.valueOf(bad));
        }
    }

    private static Condition.Facts facts(int online, String time, long balance) {
        return new Condition.Facts() {
            @Override public boolean permission(String node) { return node.equals("vip"); }
            @Override public String world() { return "world"; }
            @Override public String rank() { return "vip"; }
            @Override public String gamemode() { return "SURVIVAL"; }
            @Override public long level() { return 30; }
            @Override public long playtime() { return 3600; }
            @Override public long balance() { return balance; }
            @Override public long online() { return online; }
            @Override public LocalDateTime now() { return LocalDateTime.parse("2026-12-26T" + time); } // a Saturday
            @Override public int roll() { return 24; }
            @Override public boolean module(String id) { return id.equals("economy"); }
        };
    }

    @Test
    void checksConditions() {
        Condition.Facts f = facts(5, "23:30", 50_000);
        for (String yes : new String[] {"permission vip", "not permission mvp", "world nether, world", "rank VIP", "gamemode survival", "level 30", "playtime 1h", "balance 500", "players 5",
                "time 22:00-06:00", "not time 08:00-22:00", "day sat,sun", "chance 25", "module economy"}) assertTrue(Condition.parse(yes).test(f), yes);
        for (String no : new String[] {"level 31", "balance 501", "players 6", "chance 24", "not world world", "day mon"}) assertFalse(Condition.parse(no).test(f), no);
        assertFalse(Condition.parse("balance 1").test(facts(1, "10:00", -1)), "an unknown balance is not enough");
        for (String bad : new String[] {"", "not", "happy", "level many", "time 5", "time 25:00-26:00", "chance 200", "day never", "gamemode fun"}) {
            assertThrows(IllegalArgumentException.class, () -> Condition.parse(bad), bad);
        }
        List<Condition> mixed = Condition.parseAll(List.of("level 99", "players 99"));
        assertEquals("players 99", Condition.unmet(mixed, f, false).raw());
        assertEquals("level 99", Condition.unmet(mixed, f, true).raw());
        assertNull(Condition.unmet(List.of(), f, null));
    }

    @Test
    void limitsRunsPerMinuteAndHour() {
        Deque<Long> starts = new ArrayDeque<>(List.of(1000L, 5000L, 5050L));
        assertNull(AutomationModule.limit(starts, 5055, 3, 0));
        assertEquals(2, starts.size(), "starts over an hour old are forgotten");
        assertNotNull(AutomationModule.limit(starts, 5055, 2, 0));
        assertNotNull(AutomationModule.limit(starts, 5200, 2, 2));
        assertNull(AutomationModule.limit(starts, 5200, 2, 3));
    }

    @Test
    void findsWholeWordsInChat() {
        assertTrue(AutomationModule.says("so HOW do I join?", "how do i join"));
        assertFalse(AutomationModule.says("shipping", "ship"));
        assertTrue(AutomationModule.says("a+b (c)", "(c)"));
    }

    @Test
    void blocksConsoleCommandsByEveryName() {
        assertTrue(ScriptRunner.blocked("op, stop", List.of("minecraft:OP")));
        assertTrue(ScriptRunner.blocked("op, stop", List.of("halt", "stop")));
        assertFalse(ScriptRunner.blocked("op, stop", List.of("opal")));
    }
}
