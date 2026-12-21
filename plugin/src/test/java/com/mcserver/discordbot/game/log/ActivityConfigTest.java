package com.mcserver.discordbot.game.log;

import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

import java.io.InputStream;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What config.yml and plugin.yml ship for the activity log must agree with the code that reads them. */
class ActivityConfigTest {

    @SuppressWarnings("unchecked")
    private static Map<String, Object> yaml(String resource) throws Exception {
        try (InputStream in = ActivityConfigTest.class.getResourceAsStream(resource)) {
            assertNotNull(in, resource);
            return (Map<String, Object>) new Yaml().load(in);
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> section() throws Exception {
        Map<String, Object> gameplay = (Map<String, Object>) yaml("/config.yml").get("gameplay");
        return (Map<String, Object>) gameplay.get("activity");
    }

    @Test
    void theSectionHasExactlyTheKeysTheCodeReads() throws Exception {
        assertEquals(Set.of("enabled", "kinds", "private-commands", "retention-days"), section().keySet());
        assertEquals(Boolean.TRUE, section().get("enabled"));
    }

    @Test
    void shippedKindsEqualTheBuiltInDefaultsAndAreAllKnownWords() throws Exception {
        List<?> kinds = (List<?>) section().get("kinds");
        // YAML 1.1 reads words such as y, n, on and off as booleans: every entry must have stayed text.
        for (Object word : kinds) assertTrue(word instanceof String, "not text: " + word);
        LogRules.Kinds parsed = LogRules.parseKinds(kinds.stream().map(String::valueOf).collect(Collectors.toList()));
        assertEquals(List.of(), parsed.unknown());
        assertEquals(LogRules.defaultKinds(), parsed.kinds());
        assertEquals(EnumSet.of(LogKind.JOIN, LogKind.QUIT, LogKind.DEATH), parsed.kinds(), "commands stay off unless an admin lists them");
    }

    @Test
    void shippedPrivateCommandsEqualTheBuiltInList() throws Exception {
        List<?> commands = (List<?>) section().get("private-commands");
        for (Object name : commands) assertTrue(name instanceof String, "not text: " + name);
        assertEquals(LogRules.DEFAULT_PRIVATE_COMMANDS, commands);
    }

    @Test
    void shippedRetentionIsTheDefaultAndInsideTheAllowedRange() throws Exception {
        Object days = section().get("retention-days");
        assertTrue(days instanceof Integer, String.valueOf(days));
        assertEquals(LogRules.DEFAULT_RETENTION_DAYS, days);
        assertEquals((int) (Integer) days, LogRules.retentionDays((Integer) days), "the shipped value is not clamped");
    }

    @Test
    @SuppressWarnings("unchecked")
    void theCommandAndPermissionAreDeclaredForOpsAndInTheWildcard() throws Exception {
        Map<String, Object> plugin = yaml("/plugin.yml");
        Map<String, Object> commands = (Map<String, Object>) plugin.get("commands");
        Map<String, Object> permissions = (Map<String, Object>) plugin.get("permissions");
        Map<String, Object> wildcard = (Map<String, Object>) ((Map<String, Object>) permissions.get("minecord.*")).get("children");
        Map<String, Object> declared = (Map<String, Object>) commands.get("activity");
        assertNotNull(declared, "/activity is not in plugin.yml");
        assertEquals(ActivityCommand.PERMISSION, declared.get("permission"));
        Map<String, Object> node = (Map<String, Object>) permissions.get(ActivityCommand.PERMISSION);
        assertNotNull(node, ActivityCommand.PERMISSION + " is not declared");
        assertEquals("op", node.get("default"), "reading the log is staff only");
        assertTrue(wildcard.containsKey(ActivityCommand.PERMISSION), "missing from minecord.*");
    }
}
