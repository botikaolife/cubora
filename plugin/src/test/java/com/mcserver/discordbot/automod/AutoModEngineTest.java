package com.mcserver.discordbot.automod;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class AutoModEngineTest {

    private static final long T = 1_000_000L;

    private static AutoModConfig config(String... keyValues) {
        Map<String, String> m = new HashMap<>();
        m.put("automod.enabled", "true");
        for (int i = 0; i < keyValues.length; i += 2) m.put(keyValues[i], keyValues[i + 1]);
        return AutoModConfig.from(m::get);
    }

    private static AutoModEngine.Msg msg(String text, int mentions) {
        return new AutoModEngine.Msg("g", "u", "c", text, mentions);
    }

    private static boolean hit(List<AutoModEngine.Violation> v, Rule rule) {
        return v.stream().anyMatch(x -> x.rule() == rule);
    }

    @Test
    void masterSwitchOffMeansNothingIsChecked() {
        assertTrue(new AutoModEngine().check(AutoModConfig.from(java.util.Map.of(AutoModConfig.K_ENABLED, "false")::get), msg("discord.gg/abc", 9), T).isEmpty());
    }

    @Test
    void normalChatPasses() {
        assertTrue(new AutoModEngine().check(config(), msg("hello there, anyone on?", 0), T).isEmpty());
    }

    @Test
    void theSameMessageFromSeveralMembersIsAWave() {
        AutoModEngine e = new AutoModEngine();
        AutoModConfig on = config("automod.rule.wave.enabled", "true");
        assertTrue(hit3(e, on, "one", "FREE coins at my cool server 1!"));
        assertFalse(hit(e.check(on, new AutoModEngine.Msg("g", "a", "c", "another thing to talk about", 0), T), Rule.WAVE));
        assertFalse(hit3(new AutoModEngine(), config(), "two", "FREE coins at my cool server 1!"), "off by default");
        assertFalse(hit3(new AutoModEngine(), on, "three", "good game"), "short ones are really said at once");
        AutoModEngine servers = new AutoModEngine();
        for (String g : List.of("g1", "g2", "g3")) {
            assertFalse(hit(servers.check(on, new AutoModEngine.Msg(g, "u" + g, "c", "FREE coins at my cool server", 0), T), Rule.WAVE), "not across servers");
        }
    }

    private static boolean hit3(AutoModEngine e, AutoModConfig c, String prefix, String text) {
        assertFalse(hit(e.check(c, new AutoModEngine.Msg("g", prefix + 1, "c", text, 0), T), Rule.WAVE));
        assertFalse(hit(e.check(c, new AutoModEngine.Msg("g", prefix + 2, "c", text + " 77", 0), T), Rule.WAVE));
        return hit(e.check(c, new AutoModEngine.Msg("g", prefix + 3, "c", text.toLowerCase(), 0), T), Rule.WAVE);
    }

    @Test
    void linksOnlyWhenSwitchedOn() {
        assertFalse(hit(new AutoModEngine().check(config(), msg("see https://example.com", 0), T), Rule.LINKS));
        AutoModConfig on = config("automod.rule.links.enabled", "true");
        assertTrue(hit(new AutoModEngine().check(on, msg("see https://example.com", 0), T), Rule.LINKS));
        assertFalse(hit(new AutoModEngine().check(on, msg("e.g. this", 0), T), Rule.LINKS));
    }

    @Test
    void invitesAreCaught() {
        assertTrue(hit(new AutoModEngine().check(config(), msg("join discord.gg/abc123 now", 0), T), Rule.INVITES));
        assertTrue(hit(new AutoModEngine().check(config(), msg("https://discord.com/invite/xyz", 0), T), Rule.INVITES));
    }

    @Test
    void mentionLimit() {
        assertTrue(hit(new AutoModEngine().check(config(), msg("hi", 5), T), Rule.MENTIONS));
        assertFalse(hit(new AutoModEngine().check(config(), msg("hi", 4), T), Rule.MENTIONS));
    }

    @Test
    void bannedWordsUseWordBoundariesAndSeeThroughZeroWidthTricks() {
        AutoModConfig cfg = config("automod.words", "badword, Two Words");
        assertTrue(hit(new AutoModEngine().check(cfg, msg("that is a BadWord!", 0), T), Rule.WORDS));
        assertTrue(hit(new AutoModEngine().check(cfg, msg("say two words please", 0), T), Rule.WORDS));
        assertTrue(hit(new AutoModEngine().check(cfg, msg("b\u200Badword", 0), T), Rule.WORDS));
        assertFalse(hit(new AutoModEngine().check(cfg, msg("badwording is a different word", 0), T), Rule.WORDS));
    }

    @Test
    void emptyBannedListNeverMatches() {
        assertFalse(hit(new AutoModEngine().check(config(), msg("anything", 0), T), Rule.WORDS));
    }

    @Test
    void capsRuleIsOffByDefaultAndRespectsMinimumLength() {
        assertFalse(hit(new AutoModEngine().check(config(), msg("STOP SHOUTING AT EVERYONE PLEASE", 0), T), Rule.CAPS));
        AutoModConfig on = config("automod.rule.caps.enabled", "true");
        assertTrue(hit(new AutoModEngine().check(on, msg("STOP SHOUTING AT EVERYONE PLEASE", 0), T), Rule.CAPS));
        assertFalse(hit(new AutoModEngine().check(on, msg("OK GO", 0), T), Rule.CAPS));
    }

    @Test
    void repeatedCharactersAndWords() {
        assertTrue(hit(new AutoModEngine().check(config(), msg("aaaaaaaaaaaaaa", 0), T), Rule.REPEAT));
        assertTrue(hit(new AutoModEngine().check(config(), msg("buy buy buy buy buy buy", 0), T), Rule.REPEAT));
        assertFalse(hit(new AutoModEngine().check(config(), msg("no way, that is fine", 0), T), Rule.REPEAT));
    }

    @Test
    void spamNeedsManyMessagesInTheWindow() {
        AutoModConfig cfg = config();
        AutoModEngine fast = new AutoModEngine();
        List<AutoModEngine.Violation> last = List.of();
        for (int i = 0; i < 5; i++) last = fast.check(cfg, msg("message " + i, 0), T + i * 500L);
        assertTrue(hit(last, Rule.SPAM));

        AutoModEngine slow = new AutoModEngine();
        for (int i = 0; i < 5; i++) last = slow.check(cfg, msg("message " + i, 0), T + i * 10_000L);
        assertFalse(hit(last, Rule.SPAM));
    }

    @Test
    void duplicatesAndReset() {
        AutoModConfig cfg = config();
        AutoModEngine engine = new AutoModEngine();
        List<AutoModEngine.Violation> last = List.of();
        for (int i = 0; i < 3; i++) last = engine.check(cfg, msg("Same thing again", 0), T + i * 1000L);
        assertTrue(hit(last, Rule.DUPLICATE));
        engine.reset("g", "u");
        assertFalse(hit(engine.check(cfg, msg("Same thing again", 0), T + 5000), Rule.DUPLICATE));
    }

    @Test
    void rulesCanBeSwitchedOffIndividually() {
        AutoModConfig cfg = config("automod.rule.invites.enabled", "false");
        assertFalse(hit(new AutoModEngine().check(cfg, msg("discord.gg/abc", 0), T), Rule.INVITES));
    }

    @Test
    void staffAndExemptionsSkipTheChecks() {
        AutoModConfig cfg = config("automod.exempt-roles", "r1", "automod.exempt-channels", "c9");
        assertTrue(AutoModEngine.isExempt(cfg, "c", Set.of(), true));
        assertTrue(AutoModEngine.isExempt(cfg, "c", Set.of("r1"), false));
        assertTrue(AutoModEngine.isExempt(cfg, "c9", Set.of(), false));
        assertFalse(AutoModEngine.isExempt(cfg, "c", Set.of("r2"), false));
    }

    @Test
    void badStoredValuesFallBackToDefaults() {
        assertEquals(5, config("automod.value.spam-messages", "999").spamMessages());
        assertEquals(5, config("automod.value.spam-messages", "abc").spamMessages());
        assertEquals(8, config("automod.value.spam-messages", "8").spamMessages());
        assertTrue(config("automod.rule.spam.actions", "delete,banana").rule(Rule.SPAM).actions().contains(Action.WARN));
        assertEquals(Set.of(Action.DELETE, Action.TIMEOUT), config("automod.rule.spam.actions", "delete timeout").rule(Rule.SPAM).actions());
    }

    @Test
    void actionParsingRejectsTypos() {
        assertEquals(null, Action.parseList("delete,nuke"));
        assertEquals("delete,warn", Action.format(Action.parseList("warn, delete")));
    }
}
