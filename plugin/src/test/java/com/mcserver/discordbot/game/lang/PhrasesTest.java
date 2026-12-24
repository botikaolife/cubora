package com.mcserver.discordbot.game.lang;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class PhrasesTest {

    private static Phrases of(Map<String, String> entries) {
        return Phrases.of(entries, m -> { throw new AssertionError(m); });
    }

    @Test
    void translatesWholeTextsAndTextsWithParts() {
        Phrases p = of(Map.of("Unknown command.", "Unbekannter Befehl.", "You paid {1} to {2}.", "{2} hat {1} bekommen.", "on", "an", "{1} is now {2}.", "{1} ist jetzt {2}."));
        assertEquals("Unbekannter Befehl.", p.translate("Unknown command."));
        assertEquals("Steve hat $5 bekommen.", p.translate("You paid $5 to Steve."));
        assertEquals("Homes ist jetzt an.", p.translate("Homes is now on."), "a fixed word inside is translated too");
        assertEquals("Something else.", p.translate("Something else."));
        assertEquals("\u00a7aUnbekannter Befehl.", p.translate("\u00a7aUnknown command."));
    }

    @Test
    void whatAPlayerWroteStaysWhatItWas() {
        Phrases p = of(Map.of("From {1}: {2}", "&aVon {1}: {2}", "secret", "geheim"));
        assertEquals("\u00a7aVon Alex: &c{1} $1 \\ hi", p.translate("From Alex: &c{1} $1 \\ hi"));
    }

    @Test
    void theMostSpecificEntryWins() {
        Phrases p = of(Map.of("{1} is not online.", "A {1}", "The clan {1} is not online.", "B {1}"));
        assertEquals("B X", p.translate("The clan X is not online."));
        assertEquals("A X", p.translate("X is not online."));
    }

    @Test
    void refusesEntriesThatCannotWork() {
        assertNotNull(Phrases.problem("Hello {1}", "Hallo {2}"));
        assertNotNull(Phrases.problem("Hello {1}{2}", "Hallo {1}"));
        assertNotNull(Phrases.problem("{1}: {2}", "{1}: {2}"));
        assertNotNull(Phrases.problem("Hello", " "));
        assertNull(Phrases.problem("Hello {1}", "Hallo"));
        List<String> warned = new ArrayList<>();
        assertEquals("Hello Bob", Phrases.of(Map.of("Hello {1}", "Hallo {3}"), warned::add).translate("Hello Bob"));
        assertEquals(1, warned.size());
    }

    @Test
    void everyTranslationIsUsableAndTheEnglishListIsThere() {
        Set<String> known = new HashSet<>(LanguageFiles.known());
        assertTrue(known.size() > 3000);
        // A line for a text that has changed since is allowed: it is just not used, and must not block a translator.
        for (String code : LanguageFiles.bundledCodes()) {
            LanguageFiles.bundled(code).forEach((from, to) -> assertNull(Phrases.problem(from, to), code + ": " + from));
        }
    }

    @Test
    void discordRequestsAreTranslatedButNamesAndPlayerChatAreNot() {
        Phrases p = Phrases.plain(Map.of("Ping", "Pong & co", "Shows the ping", "Zeigt den Ping", "Hello {1}!", "Hallo {1}!"));
        String commands = DiscordWords.rewrite("[{\"name\":\"Ping\",\"description\":\"Shows the ping\"}]", true, p::translate);
        assertTrue(commands.contains("\"name\":\"Ping\"") && commands.contains("Zeigt den Ping"), commands);
        String reply = DiscordWords.rewrite("{\"type\":4,\"data\":{\"content\":\"Hello Sam!\\nPing\",\"components\":[{\"components\":[{\"custom_id\":\"Ping\",\"label\":\"Ping\"}]}]}}", false, p::translate);
        assertTrue(reply.contains("Hallo Sam!\\nPong & co") && reply.contains("\"custom_id\":\"Ping\"") && reply.contains("\"label\":\"Pong & co\""), reply);
        String chat = "{\"username\":\"Sam\",\"content\":\"Ping\"}";
        assertEquals(chat, DiscordWords.rewrite(chat, false, p::translate));
    }

    @Test
    void picksTheLanguageOfThePlayer() {
        Set<String> have = Set.of("de", "pt_br");
        assertEquals("de", LanguageModule.pick(Locale.forLanguageTag("de-AT"), have, "es"));
        assertEquals("pt_br", LanguageModule.pick(Locale.forLanguageTag("pt-BR"), have, "es"));
        assertEquals("en", LanguageModule.pick(Locale.forLanguageTag("en-US"), have, "es"));
        assertEquals("es", LanguageModule.pick(Locale.forLanguageTag("ja-JP"), have, "es"));
        assertFalse(LanguageFiles.isCode("../de"));
    }
}
