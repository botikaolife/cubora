package com.mcserver.discordbot.bridge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class BridgeHardeningTest {

    @Test
    void escapingCannotPushALineOverTheLimit() {
        String out = BridgeFormat.chat("Steve", "*".repeat(1500));
        assertTrue(out.length() <= 2000, "was " + out.length());
        assertTrue(out.endsWith("\\*…"));
    }

    @Test
    void cutNeverLeavesHalfAnEscapeOrEmoji() {
        // The 1800th character is the backslash of an escape.
        assertTrue(BridgeFormat.chat("S", "x".repeat(1799) + "**").endsWith("x…"));
        String emoji = BridgeFormat.chat("S", "x".repeat(1799) + "\uD83D\uDE00");
        assertTrue(emoji.endsWith("x…"));
    }

    @Test
    void maskedLinksAndLineBreaksAreDefused() {
        assertEquals("**S** \\[free](http://x) #\u200b hi",
                BridgeFormat.chat("S", "[free](http://x)\n# hi"));
    }

    @Test
    void inboundDropsDirectionOverridesAndLineSeparators() {
        assertEquals("abc d e", BridgeInbound.sanitize("a\u202Eb\u2066c\u2028d\u0085e", 100));
    }

    @Test
    void inboundCutKeepsEmojiWhole() {
        assertEquals("ab…", BridgeInbound.sanitize("ab\uD83D\uDE00cd", 3));
    }

    @Test
    void filesAndStickersAreNamed() {
        assertEquals("[attachment]", BridgeInbound.line("", 1, 0, 256));
        assertEquals("look [3 attachments] [sticker]", BridgeInbound.line("look", 3, 1, 256));
        assertEquals("", BridgeInbound.line("  ", 0, 0, 256));
    }

    @Test
    void throttleAllowsABurstThenRefills() {
        BridgeThrottle t = new BridgeThrottle(2, 1000);
        assertTrue(t.allow("a", 0));
        assertTrue(t.allow("a", 0));
        assertFalse(t.allow("a", 999));
        assertTrue(t.allow("a", 1000));
        assertFalse(t.allow("a", 1000));
        assertEquals(2, t.takeDropped("a"));
        assertEquals(0, t.takeDropped("a"));
    }

    @Test
    void throttleIsPerKeyAndNeverSavesUpMoreThanTheBurst() {
        BridgeThrottle t = new BridgeThrottle(1, 1000);
        assertTrue(t.allow("a", 0));
        assertTrue(t.allow("b", 0));
        assertTrue(t.allow("a", 60_000));
        assertFalse(t.allow("a", 60_000));
        assertFalse(t.allow("a", 10));
        assertEquals(0, t.takeDropped("nobody"));
    }

    @Test
    void anEventNeedsBothTheModuleAndItsSwitch() {
        Set<String> on = new HashSet<>(Set.of("bridge.chat"));
        boolean[] module = {true};
        BridgeSwitches s = new BridgeSwitches(() -> module[0], on::contains);
        assertTrue(s.relays(BridgeEvent.CHAT));
        assertFalse(s.relays(BridgeEvent.DEATHS));
        module[0] = false;
        assertFalse(s.relays(BridgeEvent.CHAT));
    }

    @Test
    void labelsAndKeys() {
        assertEquals(BridgeEvent.JOIN_QUIT, BridgeEvent.byLabel("Join-Quit"));
        assertNull(BridgeEvent.byLabel("off"));
        assertEquals("bridge.minecraft-to-discord.deaths", BridgeEvent.DEATHS.legacyPath());
    }

    @Test
    void linksPicturesAndFilesBecomeShortWordsToClick() {
        List<BridgeInbound.Part> parts = BridgeInbound.parts("look https://example.org/a_b?c=1 nice", List.of(
                new BridgeInbound.File("https://cdn/x.png", true, false), new BridgeInbound.File("https://cdn/x.mp4", false, true),
                new BridgeInbound.File("https://cdn/x.zip", false, false)), 1, 256);
        assertEquals(List.of("look", "[link]", "nice", "[picture]", "[video]", "[file]", "[sticker]"),
                parts.stream().map(BridgeInbound.Part::text).toList());
        assertEquals("https://example.org/a_b?c=1", parts.get(1).url());
        assertEquals("https://cdn/x.png", parts.get(3).url());
        assertNull(parts.get(0).url());
        assertTrue(BridgeInbound.parts("  ", List.of(), 0, 256).isEmpty());
        assertTrue(BridgeInbound.parts("\u00a7", List.of(), 0, 256).isEmpty());
    }

    @Test
    void theWordsAroundLinksStayUnderTheLimitTogether() {
        List<BridgeInbound.Part> parts = BridgeInbound.parts("a".repeat(200) + " https://x.org " + "b".repeat(200), List.of(), 0, 256);
        int words = parts.stream().filter(p -> p.url() == null).mapToInt(p -> p.text().length()).sum();
        assertTrue(words <= 258, "with the cut marks: " + words);
    }

    @Test
    void aNameDiscordRefusesIsNotUsedForTheWebhook() {
        assertTrue(PlayerWebhook.usable("Steve"));
        assertFalse(PlayerWebhook.usable("xDiscordx"));
        assertFalse(PlayerWebhook.usable("Clyde"));
        assertFalse(PlayerWebhook.usable(""));
    }
}
