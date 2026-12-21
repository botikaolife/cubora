package com.mcserver.discordbot.commands.server;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class WorldParseTest {

    @Test
    void parsesTimeWords() {
        assertEquals(1000, WorldCommand.parseTime("day"));
        assertEquals(18000, WorldCommand.parseTime("MIDNIGHT"));
    }

    @Test
    void parsesTimeNumbersAndRejectsBadInput() {
        assertEquals(0, WorldCommand.parseTime("0"));
        assertEquals(24000, WorldCommand.parseTime("24000"));
        assertEquals(-1, WorldCommand.parseTime("24001"));
        assertEquals(-1, WorldCommand.parseTime("-5"));
        assertEquals(-1, WorldCommand.parseTime("soon"));
        assertEquals(-1, WorldCommand.parseTime(""));
    }
}
