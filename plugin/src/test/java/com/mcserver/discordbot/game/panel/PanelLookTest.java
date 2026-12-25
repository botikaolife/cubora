package com.mcserver.discordbot.game.panel;

import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PanelLookTest {

    private static List<String> own(String text) {
        return PanelLook.own(text, Map.of("money", "", "world", "Lobby", "player", "Kata$1")::get);
    }

    @Test
    void ownLinesHaveColoursAndWords() {
        assertEquals(List.of("§7play.example.com", "In Lobby", "Hi Kata$1"), own("&7play.example.com | In {world}|Hi {player}"));
        assertEquals(List.of(), own("  "));
    }

    @Test
    void aLineWithNothingToSayIsLeftAwayAndAnUnknownWordStays() {
        assertEquals(List.of("{moon}"), own("{money} coins|{moon}"));
        assertEquals(List.of(" coins in Lobby".strip()), own("coins in {world}"));
    }

    @Test
    void coloursAreNamesOrNumbers() {
        assertEquals(NamedTextColor.AQUA, PanelLook.colour("Aqua"));
        assertEquals(NamedTextColor.LIGHT_PURPLE, PanelLook.colour("light purple"));
        assertEquals(TextColor.color(0xff8800), PanelLook.colour("#ff8800"));
        assertEquals(NamedTextColor.GOLD, PanelLook.colour("nonsense"));
        assertEquals(NamedTextColor.GOLD, PanelLook.colour("#zz"));
    }
}
