package com.mcserver.discordbot.game.announce;

import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What config.yml and plugin.yml ship for the announcements must agree with the code that reads them. */
class AnnounceConfigTest {

    private static String text(String resource) throws Exception {
        try (InputStream in = AnnounceConfigTest.class.getResourceAsStream(resource)) {
            assertNotNull(in, resource);
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> yaml(String resource) throws Exception {
        return (Map<String, Object>) new Yaml().load(text(resource));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> section() throws Exception {
        Map<String, Object> gameplay = (Map<String, Object>) yaml("/config.yml").get("gameplay");
        return (Map<String, Object>) gameplay.get("announcements");
    }

    /** The commented examples above {@code messages: []}, with the leading "# " removed, as the YAML list they stand for. */
    private static List<?> exampleList() throws Exception {
        List<String> lines = text("/config.yml").lines().toList();
        int from = lines.indexOf("    # Examples:");
        int to = lines.indexOf("    messages: []");
        assertTrue(from >= 0 && to > from, "the examples block is missing or out of place");
        List<String> body = new ArrayList<>();
        for (String line : lines.subList(from + 1, to)) {
            assertTrue(line.startsWith("    # "), "an example line is not a comment: " + line);
            body.add(line.substring("    # ".length()));
        }
        return (List<?>) new Yaml().load(String.join("\n", body));
    }

    @Test
    void theSectionHasExactlyTheKeysTheCodeReads() throws Exception {
        assertEquals(Set.of("enabled", "interval-seconds", "mode", "messages"), section().keySet());
        assertEquals(Boolean.TRUE, section().get("enabled"));
    }

    @Test
    void shippedIntervalAndModeAreTheDefaultsAndNotClamped() throws Exception {
        Object interval = section().get("interval-seconds");
        assertTrue(interval instanceof Integer, String.valueOf(interval));
        assertEquals(AnnounceRules.DEFAULT_INTERVAL_SECONDS, interval);
        assertEquals((int) (Integer) interval, AnnounceRules.intervalSeconds((Integer) interval));
        Object mode = section().get("mode");
        assertTrue(mode instanceof String, "not text: " + mode);
        AnnounceRules.ModeRead read = AnnounceRules.parseMode((String) mode);
        assertEquals(null, read.unknown());
        assertEquals(AnnounceMode.ORDER, read.mode());
    }

    @Test
    void theShippedListIsEmptySoAnUpgradeSendsNothing() throws Exception {
        Object messages = section().get("messages");
        assertTrue(messages instanceof List<?> l && l.isEmpty(), String.valueOf(messages));
        AnnounceService.Configured c = new AnnounceService().configure((List<?>) messages, 300, "order");
        assertEquals(List.of(), c.settings().messages());
        assertEquals(List.of(), c.problems());
    }

    @Test
    void everyShippedExampleParsesWithNoProblems() throws Exception {
        List<?> examples = exampleList();
        assertEquals(4, examples.size());
        AnnounceRules.Parsed parsed = AnnounceRules.parse(examples);
        assertEquals(List.of(), parsed.problems());
        assertEquals(4, parsed.messages().size());
        assertTrue(parsed.messages().stream().anyMatch(a -> a.permission() != null), "an example shows permission");
        assertTrue(parsed.messages().stream().anyMatch(a -> !a.worlds().isEmpty()), "an example shows worlds");
        assertTrue(parsed.messages().stream().anyMatch(a -> a.permission() == null && a.worlds().isEmpty() && a.text().contains("%player%")),
                "a plain example shows a placeholder");
    }

    @Test
    @SuppressWarnings("unchecked")
    void theCommandAndPermissionAreDeclaredForOpsAndInTheWildcard() throws Exception {
        Map<String, Object> plugin = yaml("/plugin.yml");
        Map<String, Object> commands = (Map<String, Object>) plugin.get("commands");
        Map<String, Object> permissions = (Map<String, Object>) plugin.get("permissions");
        Map<String, Object> wildcard = (Map<String, Object>) ((Map<String, Object>) permissions.get("minecord.*")).get("children");
        Map<String, Object> declared = (Map<String, Object>) commands.get("announcements");
        assertNotNull(declared, "/announcements is not in plugin.yml");
        assertEquals(AnnounceCommand.PERMISSION, declared.get("permission"));
        Map<String, Object> node = (Map<String, Object>) permissions.get(AnnounceCommand.PERMISSION);
        assertNotNull(node, AnnounceCommand.PERMISSION + " is not declared");
        assertEquals("op", node.get("default"), "managing announcements is staff only");
        assertTrue(wildcard.containsKey(AnnounceCommand.PERMISSION), "missing from minecord.*");
    }
}
