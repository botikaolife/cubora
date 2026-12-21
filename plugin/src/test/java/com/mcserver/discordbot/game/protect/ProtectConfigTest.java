package com.mcserver.discordbot.game.protect;

import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

import java.io.InputStream;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What config.yml and plugin.yml ship for spawn protection must agree with the code that reads them. */
class ProtectConfigTest {

    @SuppressWarnings("unchecked")
    private static Map<String, Object> yaml(String resource) throws Exception {
        try (InputStream in = ProtectConfigTest.class.getResourceAsStream(resource)) {
            assertNotNull(in, resource);
            return (Map<String, Object>) new Yaml().load(in);
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> section() throws Exception {
        return (Map<String, Object>) ((Map<String, Object>) yaml("/config.yml").get("gameplay")).get("protection");
    }

    @Test
    void theSectionHasExactlyTheKeysTheCodeReads() throws Exception {
        assertEquals(Set.of("enabled", "radius", "worlds", "actions"), section().keySet());
        assertEquals(Boolean.TRUE, section().get("enabled"));
    }

    @Test
    void theShippedValuesParseWithNoProblemsAndEqualTheDefaults() throws Exception {
        Map<String, Object> s = section();
        ProtectRules.Parsed parsed = ProtectRules.parse(s.get("radius"), s.get("worlds"), s.get("actions"));
        assertEquals(List.of(), parsed.problems());
        assertEquals(ProtectSettings.defaults(), parsed.settings());
        assertTrue(s.get("worlds") instanceof List<?> l && l.isEmpty());
        assertTrue(s.get("actions") instanceof List<?>, "YAML must give a list, not text");
    }

    @Test
    @SuppressWarnings("unchecked")
    void theCommandAndPermissionsAreDeclaredForOpsAndInTheWildcard() throws Exception {
        Map<String, Object> plugin = yaml("/plugin.yml");
        Map<String, Object> commands = (Map<String, Object>) plugin.get("commands");
        Map<String, Object> permissions = (Map<String, Object>) plugin.get("permissions");
        Map<String, Object> wildcard = (Map<String, Object>) ((Map<String, Object>) permissions.get("minecord.*")).get("children");
        Map<String, Object> declared = (Map<String, Object>) commands.get("protection");
        assertNotNull(declared, "/protection is not in plugin.yml");
        assertEquals("minecord.protection", declared.get("permission"));
        for (String node : List.of("minecord.protection", "minecord.protection.bypass")) {
            Map<String, Object> n = (Map<String, Object>) permissions.get(node);
            assertNotNull(n, node + " is not declared");
            assertEquals("op", n.get("default"), node);
            assertTrue(wildcard.containsKey(node), node + " missing from minecord.*");
        }
    }
}
