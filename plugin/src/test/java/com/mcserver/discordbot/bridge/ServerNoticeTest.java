package com.mcserver.discordbot.bridge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ServerNoticeTest {

    @Test
    void shortVersionDropsTheBuildSuffix() {
        assertEquals("1.20.4", ServerNotice.shortVersion("1.20.4-R0.1-SNAPSHOT"));
        assertEquals("1.20.4", ServerNotice.shortVersion("  1.20.4  "));
        assertEquals("26.3", ServerNotice.shortVersion("26.3.build.277-stable"));
        assertEquals("26.1.2", ServerNotice.shortVersion("26.1.2.build.23-alpha"));
        assertEquals("", ServerNotice.shortVersion(null));
        assertEquals("", ServerNotice.shortVersion("   "));
        assertEquals("-x", ServerNotice.shortVersion("-x"));
    }

    @Test
    void startedNamesVersionAndCapacity() {
        assertEquals("\uD83D\uDFE2 **Server started** \u00b7 Minecraft 1.20.4 \u00b7 up to 20 players",
                ServerNotice.started("1.20.4", 20));
    }

    @Test
    void startedLeavesOutWhatIsUnknown() {
        assertEquals("\uD83D\uDFE2 **Server started**", ServerNotice.started(null, 0));
        assertEquals("\uD83D\uDFE2 **Server started**", ServerNotice.started("  ", -5));
        assertEquals("\uD83D\uDFE2 **Server started** \u00b7 Minecraft 1.20.4", ServerNotice.started("1.20.4", 0));
        assertEquals("\uD83D\uDFE2 **Server started** \u00b7 up to 1 player", ServerNotice.started("", 1));
    }

    @Test
    void startedCapsAnAbsurdPlayerCount() {
        assertTrue(ServerNotice.started("1", Integer.MAX_VALUE).endsWith("up to 100000 players"));
    }

    @Test
    void startedCannotInjectMarkdownMentionsOrLines() {
        String out = ServerNotice.started("**x**\n@everyone #general", 5);
        assertFalse(out.contains("\n"));
        assertFalse(out.contains("@everyone"));
        assertTrue(out.contains("\\*\\*x\\*\\*"));
        assertTrue(out.contains("@\u200beveryone"));
    }

    @Test
    void startedStripsColourCodesAndBoundsALongVersion() {
        assertTrue(ServerNotice.started("\u00a7c1.20", 5).contains("Minecraft 1.20 "));
        String out = ServerNotice.started("v".repeat(500), 5);
        assertTrue(out.length() < 120);
        assertTrue(out.contains("\u2026"));
    }

    @Test
    void startedNeverEndsInAHalfEscape() {
        // 31 characters then a "*" that escapes to two: the cut would land between the backslash and the star.
        String out = ServerNotice.started("a".repeat(31) + "*" + "b".repeat(10), 5);
        int at = out.indexOf('\u2026');
        assertTrue(at > 0);
        assertFalse(out.substring(0, at).endsWith("\\") && !out.substring(0, at).endsWith("\\\\"));
    }

    @Test
    void stoppedShowsUptime() {
        assertEquals("\uD83D\uDD34 **Server stopped** \u00b7 was up for 2h 5m", ServerNotice.stopped(2 * 3600 + 5 * 60 + 30));
        assertEquals("\uD83D\uDD34 **Server stopped** \u00b7 was up for 45s", ServerNotice.stopped(45));
    }

    @Test
    void stoppedReadsANegativeUptimeAsZero() {
        assertEquals("\uD83D\uDD34 **Server stopped** \u00b7 was up for 0s", ServerNotice.stopped(-30));
    }

    @Test
    void theSixthEventIsTheServerNoticeWithItsOwnKeyAndLegacyPath() {
        assertEquals(BridgeEvent.SERVER, BridgeEvent.byLabel("Server"));
        assertEquals("bridge.server", BridgeEvent.SERVER.key());
        assertEquals("bridge.minecraft-to-discord.server", BridgeEvent.SERVER.legacyPath());
        assertEquals(6, BridgeEvent.values().length);
    }
}
