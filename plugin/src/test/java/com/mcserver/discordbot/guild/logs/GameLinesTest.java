package com.mcserver.discordbot.guild.logs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class GameLinesTest {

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
}
