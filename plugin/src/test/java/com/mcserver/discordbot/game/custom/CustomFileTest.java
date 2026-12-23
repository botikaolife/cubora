package com.mcserver.discordbot.game.custom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CustomFileTest {

    @TempDir
    Path dir;

    private CustomFile<Rule> rules(String yaml) throws Exception {
        Path file = dir.resolve("automations.yml");
        Files.writeString(file, yaml);
        CustomFile<Rule> f = new CustomFile<>(file.toFile(), "rules", (id, s) -> Rule.parse(id, s, n -> true), w -> { });
        f.reload();
        return f;
    }

    private static final String GOOD = "# keep this comment\nrules:\n  hello:\n    when: join\n    do:\n      - \"message Hi\"\n  broken:\n    when: never\n";

    @Test
    void aBrokenEntryIsLeftOutAndTheRestWorks() throws Exception {
        CustomFile<Rule> f = rules(GOOD);
        assertEquals(List.of("hello"), List.copyOf(f.all().keySet()));
        assertTrue(f.problems().get("broken").contains("never"));
    }

    @Test
    void aBrokenFileChangesNothing() throws Exception {
        CustomFile<Rule> f = rules(GOOD);
        Files.writeString(dir.resolve("automations.yml"), "rules: [\n  oops: {");
        assertFalse(f.reload());
        assertNotNull(f.get("hello"));
        assertThrows(IllegalArgumentException.class, () -> f.edit("hello", false, s -> s.set("when", "quit"), (a, b) -> { }));
        assertTrue(Files.readString(dir.resolve("automations.yml")).contains("oops"));
    }

    @Test
    void anEditKeepsCommentsAndEditsMadeByHand() throws Exception {
        CustomFile<Rule> f = rules(GOOD);
        Files.writeString(dir.resolve("automations.yml"), GOOD.replace("message Hi", "message Hello"));
        Rule r = f.edit("hello", false, s -> Fields.edit(s, "do", new String[] {"add", "broadcast", "{player}", "joined"}), (a, b) -> { });
        assertEquals(List.of("message Hello", "broadcast {player} joined"), r.steps().stream().map(Step::raw).toList());
        String text = Files.readString(dir.resolve("automations.yml"));
        assertTrue(text.contains("# keep this comment") && text.contains("never"), text);
    }

    @Test
    void aWrongOrRefusedChangeIsNotSaved() throws Exception {
        CustomFile<Rule> f = rules(GOOD);
        assertThrows(IllegalArgumentException.class, () -> f.edit("hello", false, s -> s.set("cooldown", "soon"), (a, b) -> { }));
        assertThrows(IllegalArgumentException.class, () -> f.edit("hello", false, s -> s.set("when", "quit"), (a, b) -> {
            throw new IllegalArgumentException("no");
        }));
        assertThrows(IllegalArgumentException.class, () -> f.edit("hello", true, s -> { }, (a, b) -> { }));
        assertThrows(IllegalArgumentException.class, () -> f.edit("Bad Name", true, s -> { }, (a, b) -> { }));
        assertEquals("join", f.get("hello").trigger().raw());
        assertEquals(GOOD, Files.readString(dir.resolve("automations.yml")));
        f.delete("hello");
        assertNull(f.get("hello"));
    }

    @Test
    void linesCanBeMovedAndRemoved() {
        ConfigurationSection s = new YamlConfiguration();
        for (String l : List.of("a", "b", "c")) Fields.edit(s, "do", new String[] {"add", l});
        Fields.edit(s, "do", new String[] {"move", "3", "1"});
        Fields.edit(s, "do", new String[] {"insert", "2", "x", "y"});
        Fields.edit(s, "do", new String[] {"remove", "4"});
        assertEquals(List.of("c", "x y", "a"), Fields.lines(s, "do"));
        assertThrows(IllegalArgumentException.class, () -> Fields.edit(s, "do", new String[] {"remove", "9"}));
        assertThrows(IllegalArgumentException.class, () -> Fields.edit(s, "do", new String[] {"add"}));
    }

    private static ConfigurationSection yaml(String text) throws Exception {
        YamlConfiguration y = new YamlConfiguration();
        y.loadFromString(text);
        return y;
    }

    @Test
    void readsCommandsMenusAndBundles() throws Exception {
        CustomCommand c = CustomCommand.parse("hi", yaml("aliases: [hey]\nargs: 1\ncooldown: 5m\ndo: ['broadcast {arg1} {args}']\n"), n -> true);
        assertEquals(300, c.cooldown());
        assertThrows(IllegalArgumentException.class, () -> CustomCommand.parse("hi", yaml("description: x\n"), n -> true));
        assertThrows(IllegalArgumentException.class, () -> CustomCommand.parse("hi", yaml("discord: 'Hi {player}'\n"), n -> true));

        MenuDef m = MenuDef.parse("m", yaml("rows: 2\nitems:\n  18:\n    icon: stone\n    do: ['command spawn']\n"), "STONE"::equals);
        assertEquals("STONE", m.items().get(18).icon());
        assertThrows(IllegalArgumentException.class, () -> MenuDef.parse("m", yaml("rows: 1\nitems:\n  10:\n    icon: STONE\n"), n -> true));
        assertThrows(IllegalArgumentException.class, () -> MenuDef.parse("m", yaml("rows: 7\n"), n -> true));

        Bundle b = Bundle.parse("b", yaml("rewards: ['MONEY 5', 'ITEM DIRT 1', 'MONEY 10']\n"), n -> true);
        assertEquals(2, b.rewards().size());
        assertEquals(1500, b.rewards().get(0).amount());
    }

    @Test
    void aRuleRefusesWhatCannotWork() throws Exception {
        for (String bad : List.of("when: daily 18:00\nonce: true\n", "when: playtime 5h\nonce: false\n", "when: join\ntimezone: Mars\n", "when: join\nretries: 99\n",
                "when: join\nmissed: maybe\n", "when: join\ndo:\n  - message Note: this is a map\n")) {
            assertThrows(IllegalArgumentException.class, () -> Rule.parse("r", yaml(bad), n -> true), bad);
        }
        assertEquals(3600, Rule.parse("r", yaml("when: join\ncooldown: 1h\n"), n -> true).cooldown());
    }

    /** What we ship must work: every template, and the example files. */
    @Test
    void shippedFilesCanBeRead() throws Exception {
        for (String name : CustomWiring.FILES) assertNotNull(getClass().getResource("/custom/" + name), name);
        YamlConfiguration t = YamlConfiguration.loadConfiguration(new File(getClass().getResource("/custom/templates.yml").toURI()));
        Map<String, ConfigurationSection> kinds = Map.of("rules", t.getConfigurationSection("rules"), "commands", t.getConfigurationSection("commands"),
                "menus", t.getConfigurationSection("menus"), "bundles", t.getConfigurationSection("bundles"));
        kinds.forEach((kind, all) -> {
            assertFalse(all.getKeys(false).isEmpty(), kind);
            for (String id : all.getKeys(false)) {
                ConfigurationSection s = all.getConfigurationSection(id);
                assertFalse(s.getString("about", "").isBlank(), id);
                switch (kind) {
                    case "rules" -> assertFalse(Rule.parse(id, s, n -> true).steps().isEmpty(), id);
                    case "commands" -> CustomCommand.parse(id, s, n -> true);
                    case "menus" -> MenuDef.parse(id, s, n -> true);
                    default -> Bundle.parse(id, s, n -> true);
                }
            }
        });
    }
}
