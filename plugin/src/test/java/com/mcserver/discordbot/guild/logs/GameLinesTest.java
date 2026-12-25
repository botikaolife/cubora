package com.mcserver.discordbot.guild.logs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class GameLinesTest {

    @Test
    void operatorChangesAreWords() {
        assertEquals("Alex was made operator by Bo", GameLines.operatorChange("/minecraft:op Alex", "Bo"));
        assertEquals("Alex is no longer operator (by CONSOLE)", GameLines.operatorChange("deop Alex", "CONSOLE"));
        assertEquals(null, GameLines.operatorChange("/ban Alex", "Bo"));
        assertEquals(null, GameLines.operatorChange("/op", "Bo"));
    }

    @Test
    void secretsStayOutOfTheCommandLog() {
        assertEquals("/login …", GameLines.command("/login hunter2"));
        assertEquals("/essentials:msg …", GameLines.command("/essentials:msg Steve my secret"));
        assertEquals("/link …", GameLines.command("link 123456"));
        assertEquals("/gamemode creative Steve", GameLines.command("/gamemode creative Steve"));
        assertEquals("/spawn", GameLines.command("/spawn"));
    }

    @Test
    void manyLinesBecomeFewMessagesWithinTheLimit() {
        List<String> lines = java.util.Collections.nCopies(100, "x".repeat(100));
        List<String> pages = GameLines.pages(lines);
        assertEquals(3, pages.size());
        assertTrue(pages.stream().allMatch(p -> p.length() <= GameLines.MAX_MESSAGE));
        assertTrue(GameLines.pages(List.of()).isEmpty());
    }

    @org.junit.jupiter.api.Test
    void onlyWhatChangesRightsIsAnOperatorLine() {
        assertEquals("op", GameLines.staffCommand("/minecraft:op Someone"));
        assertEquals("gamemode", GameLines.staffCommand("gamemode creative"));
        for (String usual : java.util.List.of("/home", "settings discord json", "/spawn", "")) assertEquals(null, GameLines.staffCommand(usual));
        assertEquals(false, LogType.COMMANDS.on());
        assertEquals(true, LogType.OPERATORS.on());
    }

    @org.junit.jupiter.api.Test
    void aConsoleLineHasNamesAndNoLineBreaks() {
        String line = ConsoleLine.plain("<@1> in <#2> ([jump](https://discord.com/x))\n**Before**\n> a\n> [Cubora] fake\u2028x <@&3> <t:12:R>",
                id -> java.util.Map.of("@1", "ann", "#2", "#general").get(id));
        assertEquals("ann in #general Before a [Cubora] fake x 3", line);
    }
}
