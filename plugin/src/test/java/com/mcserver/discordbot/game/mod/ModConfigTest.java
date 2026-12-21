package com.mcserver.discordbot.game.mod;

import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

import java.io.InputStream;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What config.yml and plugin.yml ship for moderation must agree with the code that reads them. */
class ModConfigTest {

    @SuppressWarnings("unchecked")
    private static Map<String, Object> yaml(String resource) throws Exception {
        try (InputStream in = ModConfigTest.class.getResourceAsStream(resource)) {
            assertNotNull(in, resource);
            return (Map<String, Object>) new Yaml().load(in);
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> section() throws Exception {
        Map<String, Object> gameplay = (Map<String, Object>) yaml("/config.yml").get("gameplay");
        return (Map<String, Object>) gameplay.get("moderation");
    }

    @Test
    void shippedCommandListsEqualTheBuiltInDefaults() throws Exception {
        assertEquals(ModRules.DEFAULT_MUTED_BLOCKED, section().get("muted-blocked-commands"));
        assertEquals(ModRules.DEFAULT_FROZEN_ALLOWED, section().get("frozen-allowed-commands"));
    }

    @Test
    void shippedDefaultMuteLengthIsInRangeAndTheSectionHasNothingElse() throws Exception {
        Object minutes = section().get("default-mute-minutes");
        assertTrue(minutes instanceof Integer, String.valueOf(minutes));
        long seconds = (Integer) minutes * 60L;
        assertEquals(seconds, PunishRules.defaultSeconds((Integer) minutes), "the shipped value is not clamped");
        assertEquals(java.util.Set.of("enabled", "default-mute-minutes", "muted-blocked-commands", "frozen-allowed-commands"),
                section().keySet());
        assertEquals(Boolean.TRUE, section().get("enabled"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void commandsAndPermissionsAreDeclaredAndGrantedToOpsThroughTheWildcard() throws Exception {
        Map<String, Object> plugin = yaml("/plugin.yml");
        Map<String, Object> commands = (Map<String, Object>) plugin.get("commands");
        Map<String, Object> permissions = (Map<String, Object>) plugin.get("permissions");
        Map<String, Object> wildcard = (Map<String, Object>) ((Map<String, Object>) permissions.get("minecord.*")).get("children");
        for (String cmd : List.of("mute", "unmute", "warn", "punishments", "freeze", "unfreeze", "kitreset")) {
            Map<String, Object> declared = (Map<String, Object>) commands.get(cmd);
            assertNotNull(declared, cmd);
            String node = (String) declared.get("permission");
            assertNotNull(permissions.get(node), cmd + ": " + node + " is not declared");
            assertEquals("op", ((Map<String, Object>) permissions.get(node)).get("default"), node + " must be op only");
            assertTrue(wildcard.containsKey(node), node + " is missing from minecord.*");
        }
        assertEquals("op", ((Map<String, Object>) permissions.get(ModCommands.EXEMPT_PERMISSION)).get("default"));
        assertTrue(wildcard.containsKey(ModCommands.EXEMPT_PERMISSION));
        // The constants the command class checks at run time must be the nodes plugin.yml declares.
        for (String node : List.of(ModCommands.MUTE_PERMISSION, ModCommands.WARN_PERMISSION, ModCommands.REVOKE_PERMISSION,
                ModCommands.FREEZE_PERMISSION)) {
            assertNotNull(permissions.get(node), node + " is not declared");
            assertEquals("op", ((Map<String, Object>) permissions.get(node)).get("default"), node + " must be op only");
            assertTrue(wildcard.containsKey(node), node + " is missing from minecord.*");
        }
        assertEquals("minecord.warn", ((Map<String, Object>) commands.get("warn")).get("permission"));
        assertEquals("minecord.punishments", ((Map<String, Object>) commands.get("punishments")).get("permission"));
        assertEquals("minecord.freeze", ((Map<String, Object>) commands.get("freeze")).get("permission"));
        assertEquals("minecord.unfreeze", ((Map<String, Object>) commands.get("unfreeze")).get("permission"));
        assertEquals("minecord.kitreset", ((Map<String, Object>) commands.get("kitreset")).get("permission"));
    }
}
