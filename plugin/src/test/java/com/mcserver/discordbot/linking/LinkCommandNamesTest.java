package com.mcserver.discordbot.linking;

import com.mcserver.discordbot.game.help.HelpTopics;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

import java.io.InputStream;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Account linking in Minecraft is /link and /unlink only: no legacy command names and no aliases. */
class LinkCommandNamesTest {

    @SuppressWarnings("unchecked")
    private static Map<String, Object> yaml(String resource) throws Exception {
        try (InputStream in = LinkCommandNamesTest.class.getResourceAsStream(resource)) {
            assertNotNull(in, resource);
            return (Map<String, Object>) new Yaml().load(in);
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void pluginYmlDeclaresLinkAndUnlinkWithoutLegacyNamesOrAliases() throws Exception {
        Map<String, Object> commands = (Map<String, Object>) yaml("/plugin.yml").get("commands");
        for (String legacy : List.of("discordlink", "discordconnect", "discordunlink")) {
            assertFalse(commands.containsKey(legacy), legacy + " must be gone");
        }
        Map<String, Object> link = (Map<String, Object>) commands.get("link");
        Map<String, Object> unlink = (Map<String, Object>) commands.get("unlink");
        assertNotNull(link);
        assertNotNull(unlink);
        assertEquals("minecord.link", link.get("permission"));
        assertEquals("minecord.unlink", unlink.get("permission"));
        assertFalse(link.containsKey("aliases"), "no alias for /link");
        assertFalse(unlink.containsKey("aliases"), "no alias for /unlink");
        for (Map.Entry<String, Object> e : commands.entrySet()) {
            Object aliases = ((Map<String, Object>) e.getValue()).get("aliases");
            if (aliases instanceof List<?> l) {
                assertFalse(l.contains("dlink") || l.contains("dunlink") || l.contains("link") || l.contains("unlink"), e.getKey());
            }
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void permissionsAreDeclaredForEveryone() throws Exception {
        Map<String, Object> perms = (Map<String, Object>) yaml("/plugin.yml").get("permissions");
        assertEquals(Boolean.TRUE, ((Map<String, Object>) perms.get("minecord.link")).get("default"));
        assertEquals(Boolean.TRUE, ((Map<String, Object>) perms.get("minecord.unlink")).get("default"));
    }

    @Test
    void helpListsOnlyTheTwoLinkCommands() {
        List<String> listed = HelpTopics.all().stream().flatMap(t -> t.entries().stream()).map(HelpTopics.Entry::command).toList();
        assertTrue(listed.contains("link") && listed.contains("unlink"));
        assertFalse(listed.stream().anyMatch(c -> c.startsWith("discord")), listed.toString());
    }
}
