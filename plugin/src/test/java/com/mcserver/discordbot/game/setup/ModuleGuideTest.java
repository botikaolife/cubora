package com.mcserver.discordbot.game.setup;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.settings.ModuleCatalog;
import com.mcserver.discordbot.settings.ModuleDefinition;
import com.mcserver.discordbot.settings.ModuleSide;
import java.io.InputStream;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

/**
 * The /setup module pages name commands, config keys, permissions and tables. Every one of them is checked here
 * against the real plugin.yml, config.yml and migrations, so the page cannot describe something that is not there.
 */
class ModuleGuideTest {

    @SuppressWarnings("unchecked")
    private static Map<String, Object> yaml(String resource) throws Exception {
        try (InputStream in = ModuleGuideTest.class.getResourceAsStream(resource)) {
            assertNotNull(in, resource);
            return (Map<String, Object>) new Yaml().load(in);
        }
    }

    private static Set<String> minecraftModules() {
        Set<String> ids = new TreeSet<>();
        for (ModuleDefinition m : ModuleCatalog.defaults().modules()) if (m.side() == ModuleSide.MINECRAFT) ids.add(m.id());
        return ids;
    }

    @Test
    void everyMinecraftModuleHasAGuideAndNothingElseDoes() {
        assertEquals(minecraftModules(), new TreeSet<>(ModuleGuide.ids()));
        assertNull(ModuleGuide.find("leveling"));
        assertNull(ModuleGuide.find(null));
        assertNotNull(ModuleGuide.find("HOMES"));
    }

    @Test
    void commandsComeFromHelpTopicsAndExistInPluginYml() throws Exception {
        @SuppressWarnings("unchecked")
        Map<String, Object> declared = (Map<String, Object>) yaml("/plugin.yml").get("commands");
        for (String id : ModuleGuide.ids()) {
            List<String> commands = ModuleGuide.find(id).commands();
            // These work on their own, without commands of their own.
            if (!Set.of("visuals", "chatfilter", "vault", "placeholders", "luckperms", "bedrock", "worldedit", "regions", "api", "combatlog", "oneblock", "skins", "oldcombat").contains(id)) assertFalse(commands.isEmpty(), id + " lists no command");
            for (String c : commands) assertTrue(declared.containsKey(c.substring(1)), id + ": " + c + " is not in plugin.yml");
        }
        assertEquals(List.of("/sethome", "/home", "/homes", "/delhome", "/renamehome"), ModuleGuide.find("homes").commands());
    }

    @Test
    @SuppressWarnings("unchecked")
    void configKeysExistAndEveryTuningKeyOfTheModuleIsCovered() throws Exception {
        Map<String, Object> gameplay = (Map<String, Object>) yaml("/config.yml").get("gameplay");
        for (String id : ModuleGuide.ids()) {
            ModuleGuide.Guide guide = ModuleGuide.find(id);
            for (String key : guide.configKeys()) {
                assertNotNull(lookup(gameplay, key), id + ": gameplay." + key + " is not in config.yml");
                assertFalse(key.endsWith(".enabled") || key.equals("enabled"), id + ": the switch is not a tuning key");
            }
            Map<String, Object> section = (Map<String, Object>) gameplay.get(id);
            Set<String> own = new HashSet<>(section.keySet());
            own.remove("enabled");
            for (String key : own) {
                assertTrue(guide.configKeys().contains(id + "." + key), id + ": gameplay." + id + "." + key + " is missing from the page");
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static Object lookup(Map<String, Object> root, String dotted) {
        Object cur = root;
        for (String part : dotted.split("\\.")) {
            if (!(cur instanceof Map)) return null;
            cur = ((Map<String, Object>) cur).get(part);
        }
        return cur;
    }

    @Test
    @SuppressWarnings("unchecked")
    void permissionNodesAreDeclaredInPluginYml() throws Exception {
        Map<String, Object> perms = (Map<String, Object>) yaml("/plugin.yml").get("permissions");
        for (String id : ModuleGuide.ids()) {
            for (String node : ModuleGuide.find(id).permissions()) {
                assertTrue(perms.containsKey(node), id + ": " + node + " is not declared in plugin.yml");
            }
            for (String pattern : ModuleGuide.find(id).patterns()) assertTrue(pattern.startsWith("cubora."), pattern);
        }
    }

    @Test
    void tablesExistAfterMigrations() {
        try (Database db = Database.openInMemory()) {
            Set<String> tables = new HashSet<>(db.query("SELECT name FROM sqlite_master WHERE type = 'table'", r -> r.getString(1)));
            for (String id : ModuleGuide.ids()) {
                for (ModuleGuide.Data d : ModuleGuide.find(id).data()) {
                    assertTrue(tables.contains(d.table()), id + ": table " + d.table() + " does not exist");
                }
            }
        }
    }

    @Test
    void configRowsShowTheValueOrSayTheDefaultIsUsed() {
        ModuleGuide.Guide homes = ModuleGuide.find("homes");
        List<String> rows = ModuleGuide.configRows(homes, key -> key.equals("homes.default-limit") ? "3" : null);
        assertEquals("gameplay.homes.default-limit = 3", rows.get(0));
        assertTrue(rows.get(1).startsWith("gameplay.homes.gui = (not in config.yml"), rows.get(1));
        assertEquals(homes.configKeys().size(), rows.size());
        assertTrue(ModuleGuide.configRows(ModuleGuide.find("kits"), key -> "x").isEmpty());
    }

    @Test
    void textPageCoversEverySection() {
        List<String> homes = ModuleGuide.text("Homes", true, ModuleGuide.find("homes"), key -> "5");
        assertEquals("Homes (homes): on", homes.get(0));
        assertTrue(homes.get(1).contains("/sethome"));
        assertTrue(homes.contains("  gameplay.homes.default-limit = 5"));
        assertTrue(homes.contains("  cubora.homes.unlimited"));
        assertTrue(homes.contains("Kept when switched off (never deleted):"));

        List<String> tpa = ModuleGuide.text("Teleport requests", false, ModuleGuide.find("tpa"), key -> null);
        assertEquals("Teleport requests (tpa): off", tpa.get(0));
        assertTrue(tpa.contains("Stored data: none"));
        assertTrue(tpa.get(tpa.size() - 1).contains("memory"));

        List<String> stats = ModuleGuide.text("Statistics", true, ModuleGuide.find("stats"), key -> null);
        assertTrue(stats.contains("Tuning in config.yml: none"));
    }
}
