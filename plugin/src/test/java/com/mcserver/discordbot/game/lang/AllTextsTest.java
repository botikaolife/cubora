package com.mcserver.discordbot.game.lang;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The one file for translators has to hold exactly the texts of the three lists. */
class AllTextsTest {

    private static Set<String> keys(String name) throws Exception {
        return new LinkedHashSet<>(LanguageFiles.parse(Files.readString(Path.of("..", "translations", "en", name + ".yml"))).keySet());
    }

    @Test
    void theOneFileHasEveryTextOfTheThreeLists() throws Exception {
        Set<String> every = keys("launcher");
        every.addAll(keys("minecraft"));
        every.addAll(keys("discord"));
        assertEquals(every, keys("all"), "run python3 tools/join-texts.py");
    }
}
