package com.mcserver.discordbot.bridge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class BridgeFormatTest {

    @Test
    void chatLineIsBoldNameThenMessage() {
        assertEquals("**Steve** hello there", BridgeFormat.chat("Steve", "hello there"));
    }

    @Test
    void chatEscapesMarkdownInNameAndMessage() {
        assertEquals("**Steve\\_1** \\*\\*hi\\*\\* \\`x\\`", BridgeFormat.chat("Steve_1", "**hi** `x`"));
    }

    @Test
    void chatDefusesMentionsAndChannelLinks() {
        String out = BridgeFormat.chat("Steve", "@everyone <#123> #general");
        assertFalse(out.contains("@everyone"));
        assertTrue(out.contains("@\u200beveryone"));
        assertTrue(out.contains("#\u200bgeneral"));
    }

    @Test
    void chatTruncatesVeryLongMessages() {
        String out = BridgeFormat.chat("Steve", "x".repeat(5000));
        assertTrue(out.length() < 2000);
        assertTrue(out.endsWith("…"));
    }

    @Test
    void joinAndLeaveLines() {
        assertEquals("**Steve** joined the game", BridgeFormat.joined("Steve"));
        assertEquals("**Steve** left the game", BridgeFormat.left("Steve"));
    }

    @Test
    void advancementLine() {
        assertEquals("**Steve** made the advancement **Cover Me in Debris**",
                BridgeFormat.advancement("Steve", "Cover Me in Debris"));
    }

    @Test
    void deathStripsColourCodesAndEscapes() {
        assertEquals("Steve\\_1 was slain by Zombie", BridgeFormat.death("\u00a7cSteve_1 was slain by Zombie\u00a7r"));
    }

    @Test
    void stripLegacyCodesRemovesCodeAndLetter() {
        assertEquals("red", BridgeFormat.stripLegacyCodes("\u00a7cred"));
        assertEquals("hi", BridgeFormat.stripLegacyCodes("hi\u00a7"));
    }

    @Test
    void aLineWithoutTheNameDoesNotStartAQuoteAListOrAHeading() {
        assertEquals("hi", BridgeFormat.message("hi"));
        assertEquals("\\> no", BridgeFormat.message("> no"));
        assertEquals("\\- no", BridgeFormat.message("- no"));
        assertEquals("#\u200b no", BridgeFormat.message("# no"));
    }
}
