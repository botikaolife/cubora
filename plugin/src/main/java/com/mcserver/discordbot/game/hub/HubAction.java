package com.mcserver.discordbot.game.hub;

import com.mcserver.discordbot.game.arena.GameKind;

import java.util.List;
import java.util.Locale;

/** What a click on a figure does, and how staff write it. Pure. */
public record HubAction(Kind kind, String value) {

    public enum Kind { SURVIVAL, WORLD, GAME, GAMES, PARKOUR, COMMAND }

    public static final List<String> WORDS = List.of("survival", "world", "game", "games", "parkour", "command");

    /** Null when it can't be understood: {@code survival}, {@code world <name>}, {@code game <game>}, {@code games}, {@code parkour} or {@code command <command>}. */
    public static HubAction parse(String text) {
        String[] words = text == null ? new String[] {""} : text.strip().split("\\s+", 2);
        String value = words.length < 2 ? "" : words[1].strip();
        switch (words[0].toLowerCase(Locale.ROOT)) {
            case "survival": return value.isEmpty() ? new HubAction(Kind.SURVIVAL, "") : null;
            case "games": return value.isEmpty() ? new HubAction(Kind.GAMES, "") : null;
            case "parkour": return value.isEmpty() ? new HubAction(Kind.PARKOUR, "") : null;
            case "world": return value.isEmpty() ? null : new HubAction(Kind.WORLD, value);
            case "game": {
                GameKind game = GameKind.find(value);
                return game == null ? null : new HubAction(Kind.GAME, game.id());
            }
            case "command": {
                String line = value.startsWith("/") ? value.substring(1).strip() : value;
                return line.isEmpty() ? null : new HubAction(Kind.COMMAND, line);
            }
            default: return null;
        }
    }

    public String text() {
        String word = kind.name().toLowerCase(Locale.ROOT);
        return value.isEmpty() ? word : word + " " + value;
    }
}
