package com.mcserver.discordbot.game.help;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HelpTopicsTest {

    @Test
    void everyPluginCommandIsListedExactlyOnce() throws IOException {
        String yml;
        try (InputStream in = getClass().getResourceAsStream("/plugin.yml")) {
            assertNotNull(in);
            yml = new String(in.readAllBytes(), StandardCharsets.UTF_8).replace("\r", "");
        }
        String section = yml.substring(yml.indexOf("\ncommands:"), yml.indexOf("\npermissions:"));
        Set<String> declared = new HashSet<>();
        Matcher m = Pattern.compile("(?m)^  ([a-z]+):$").matcher(section);
        while (m.find()) declared.add(m.group(1));
        declared.remove("help");

        List<String> listed = HelpTopics.all().stream()
                .flatMap(t -> t.entries().stream()).map(HelpTopics.Entry::command).toList();
        assertEquals(declared, new HashSet<>(listed));
        assertEquals(declared.size(), listed.size(), "a command is listed twice");
    }

    @Test
    void hiddenEntriesAndEmptyTopicsAreDropped() {
        List<HelpTopics.Topic> topics = HelpTopics.visible(e -> "kits".equals(e.module()));
        assertEquals(1, topics.size());
        assertEquals("kits", topics.get(0).id());
        assertTrue(HelpTopics.visible(e -> false).isEmpty());
    }

    @Test
    void findIgnoresCase() {
        assertEquals("homes", HelpTopics.find("HoMeS").id());
        assertNull(HelpTopics.find("nope"));
    }
}
