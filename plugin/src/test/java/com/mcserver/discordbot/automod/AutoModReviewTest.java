package com.mcserver.discordbot.automod;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AutoModReviewTest {

    private static boolean matches(String words, String message) {
        AutoModConfig config = AutoModConfig.from(Map.of(AutoModConfig.K_WORDS, words)::get);
        return config.wordPattern() != null
                && config.wordPattern().matcher(AutoModEngine.clean(message)).find();
    }

    @Test
    void aPhraseMatchesAcrossExtraSpacesAndLineBreaks() {
        assertTrue(matches("bad phrase", "a bad   phrase here"));
        assertTrue(matches("bad phrase", "bad\nphrase"));
        assertFalse(matches("bad phrase", "badphrase"));
        assertFalse(matches("ass", "class"));
    }

    @Test
    void bannedWordsAreCleanedLikeMessages() {
        assertTrue(matches("\uFF42\uFF41\uFF44", "bad"));
        assertTrue(matches("b\u200Bad", "bad"));
        assertFalse(matches("\u200B", "hello !!"));
    }

    @Test
    void eachKeyHasItsOwnCooldown() {
        PunishCooldown cooldown = new PunishCooldown(30_000);
        assertTrue(cooldown.ready("u:log", 1000));
        assertTrue(cooldown.ready("u:warn", 1000));
        assertFalse(cooldown.ready("u:warn", 30_999));
        assertTrue(cooldown.ready("u:warn", 31_000));
    }

    @Test
    void aLongBannedListIsPagedWithoutLosingWords() {
        List<String> words = new ArrayList<>();
        for (int i = 0; i < 100; i++) words.add("w".repeat(55) + i);
        List<String> pages = WordPages.of(words);
        assertTrue(pages.size() > 1);
        for (String page : pages) assertTrue(page.length() <= WordPages.PAGE_LENGTH);
        assertEquals(100, String.join(", ", pages).split(", ").length);
        assertTrue(WordPages.of(List.of()).isEmpty());
    }

    private static AutoModConfig on() {
        return AutoModConfig.from(Map.of(AutoModConfig.K_ENABLED, "true", AutoModConfig.K_WORDS, "bad")::get);
    }

    private static AutoModEngine.Msg message(String content) {
        return new AutoModEngine.Msg("g", "u", "c", content, 0);
    }

    @Test
    void anEditIsCheckedForItsTextOnly() {
        AutoModEngine engine = new AutoModEngine();
        assertEquals(Rule.WORDS, engine.checkEdit(on(), message("so bad")).get(0).rule());
        assertEquals(Rule.INVITES, engine.checkEdit(on(), message("discord.gg/abc")).get(0).rule());
        assertTrue(engine.checkEdit(AutoModConfig.from(java.util.Map.of(AutoModConfig.K_ENABLED, "false")::get), message("discord.gg/abc")).isEmpty());
    }

    @Test
    void editsNeverCountTowardsSpamOrDuplicates() {
        AutoModEngine engine = new AutoModEngine();
        for (int i = 0; i < 20; i++) assertTrue(engine.checkEdit(on(), message("hello there")).isEmpty());
        assertTrue(engine.check(on(), message("hello there"), 1000).isEmpty());
    }

    @Test
    void onlyARecentEditCounts() {
        assertFalse(AutoModEngine.isFreshEdit(null, 100_000));
        assertTrue(AutoModEngine.isFreshEdit(99_000L, 100_000));
        assertTrue(AutoModEngine.isFreshEdit(101_000L, 100_000));
        assertFalse(AutoModEngine.isFreshEdit(40_000L, 100_000));
    }
}
