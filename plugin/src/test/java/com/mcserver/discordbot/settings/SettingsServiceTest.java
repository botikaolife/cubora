package com.mcserver.discordbot.settings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mcserver.discordbot.config.ConfigSource;
import com.mcserver.discordbot.db.Database;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class SettingsServiceTest {

    /** A config.yml stand-in: path -> raw string. */
    static final class MapConfig implements ConfigSource {
        final Map<String, String> values = new HashMap<>();

        @Override public String getString(String path, String def) { return values.getOrDefault(path, def); }
        @Override public boolean getBoolean(String path, boolean def) { return values.containsKey(path) ? Boolean.parseBoolean(values.get(path)) : def; }
        @Override public long getLong(String path, long def) { return values.containsKey(path) ? Long.parseLong(values.get(path)) : def; }
        @Override public List<String> getStringList(String path) { return List.of(); }
    }

    private Database db;
    private MapConfig config;
    private ModuleRegistry registry;
    private List<String> warnings;
    private long now;

    @BeforeEach
    void setUp() {
        db = Database.openInMemory();
        config = new MapConfig();
        warnings = new ArrayList<>();
        now = 1000;
        registry = new ModuleRegistry();
        registry.register(new ModuleDefinition("homes", "Homes", "Personal homes.", ModuleSide.MINECRAFT, true, "gameplay.homes.enabled"));
        registry.register(new ModuleDefinition("chatfx", "Chat effects", "Fancy chat.", ModuleSide.BOTH, false, null));
        registry.define(SettingDefinition.integer("homes.max", "homes", 3, 1, 50, "gameplay.homes.max", "Homes per player."));
        registry.define(SettingDefinition.string("homes.prefix", "homes", "[H]", 8, null, "Chat prefix."));
    }

    @AfterEach
    void tearDown() {
        db.close();
    }

    private SettingsService service() {
        SettingsService s = new SettingsService(registry, new ModuleSettingsStore(db), config, warnings::add, () -> now);
        s.load();
        return s;
    }

    @Test
    void defaultsApplyWhenNothingElseIsSet() {
        SettingsService s = service();
        assertTrue(s.isModuleEnabled("homes"));
        assertFalse(s.isModuleEnabled("chatfx"));
        assertEquals(3, s.getInt("homes.max"));
        assertEquals(SettingsService.Source.DEFAULT, s.resolve("homes.max").source());
    }

    @Test
    void configFileBeatsDefaultAndStoredBeatsConfigFile() {
        config.values.put("gameplay.homes.enabled", "false");
        config.values.put("gameplay.homes.max", "7");
        SettingsService s = service();
        assertFalse(s.isModuleEnabled("homes"));
        assertEquals(7, s.getInt("homes.max"));
        assertEquals(SettingsService.Source.CONFIG_FILE, s.resolve("homes.max").source());

        s.set("homes.max", "9", "tester");
        s.set("homes.enabled", "on", "tester");
        assertEquals(9, s.getInt("homes.max"));
        assertTrue(s.isModuleEnabled("homes"));
        assertEquals(SettingsService.Source.STORED, s.resolve("homes.max").source());
    }

    @Test
    void storedValuesSurviveRestart() {
        SettingsService s = service();
        s.set("homes.max", "12", "alice");
        s.set("homes.prefix", "Home>", "alice");
        SettingsService reopened = service();
        assertEquals(12, reopened.getInt("homes.max"));
        assertEquals("Home>", reopened.get("homes.prefix"));
        assertEquals("alice", new ModuleSettingsStore(db).updatedBy("homes.max"));
    }

    @Test
    void resetReturnsToConfigFileThenDefault() {
        config.values.put("gameplay.homes.max", "7");
        SettingsService s = service();
        s.set("homes.max", "20", "a");
        s.reset("homes.max");
        assertEquals(7, s.getInt("homes.max"));
        config.values.remove("gameplay.homes.max");
        assertEquals(3, s.getInt("homes.max"));
        assertNull(new ModuleSettingsStore(db).updatedBy("homes.max"));
    }

    @Test
    void invalidValuesAreRefusedAndChangeNothing() {
        SettingsService s = service();
        s.set("homes.max", "5", "a");
        assertThrows(SettingException.class, () -> s.set("homes.max", "0", "a"));
        assertThrows(SettingException.class, () -> s.set("homes.max", "51", "a"));
        assertThrows(SettingException.class, () -> s.set("homes.max", "lots", "a"));
        assertThrows(SettingException.class, () -> s.set("homes.enabled", "maybe", "a"));
        assertThrows(SettingException.class, () -> s.set("homes.prefix", "way too long", "a"));
        assertThrows(SettingException.class, () -> s.set("homes.prefix", "a\nb", "a"));
        assertThrows(SettingException.class, () -> s.set("nope.key", "1", "a"));
        assertThrows(SettingException.class, () -> s.set("homes.max", null, "a"));
        assertEquals(5, s.getInt("homes.max"));
        assertEquals(5, service().getInt("homes.max"));
    }

    @Test
    void booleanWordsAreNormalised() {
        SettingsService s = service();
        assertEquals("false", s.set("homes.enabled", "Off", "a"));
        assertEquals("true", s.set("homes.enabled", "ENABLED", "a"));
        assertEquals("false", s.set("homes.enabled", "no", "a"));
    }

    @Test
    void invalidConfigFileValueFallsBackToDefaultAndWarnsOnce() {
        config.values.put("gameplay.homes.max", "banana");
        SettingsService s = service();
        assertEquals(3, s.getInt("homes.max"));
        assertEquals(3, s.getInt("homes.max"));
        assertEquals(1, warnings.size());
        assertTrue(warnings.get(0).contains("gameplay.homes.max"));
    }

    @Test
    void invalidStoredValueIsIgnoredNotDeleted() {
        db.update("INSERT INTO module_settings(key, value, updated_at, updated_by) VALUES ('homes.max','9999',1,'x')");
        db.update("INSERT INTO module_settings(key, value, updated_at, updated_by) VALUES ('gone.module','1',1,'x')");
        SettingsService s = service();
        assertEquals(3, s.getInt("homes.max"));
        assertEquals(1, warnings.size());
        assertEquals(2, new ModuleSettingsStore(db).loadAll().size());
    }

    @Test
    void typedGettersRejectTheWrongType() {
        SettingsService s = service();
        assertThrows(SettingException.class, () -> s.getBoolean("homes.max"));
        assertThrows(SettingException.class, () -> s.getInt("homes.enabled"));
        assertThrows(SettingException.class, () -> s.isModuleEnabled("missing"));
    }

    @Test
    void registryRejectsDuplicatesAndOrphans() {
        assertThrows(IllegalStateException.class, () -> registry.register(
                new ModuleDefinition("homes", "Again", "Dup.", ModuleSide.MINECRAFT, true, null)));
        assertThrows(IllegalStateException.class, () -> registry.define(
                SettingDefinition.bool("x.flag", "unknown", true, null, "Orphan.")));
        assertThrows(IllegalStateException.class, () -> registry.define(
                SettingDefinition.integer("homes.max", "homes", 3, 1, 50, null, "Dup.")));
        assertThrows(IllegalArgumentException.class, () -> new ModuleDefinition("Bad Id", "x", "y", ModuleSide.BOTH, true, null));
        assertThrows(IllegalArgumentException.class, () -> new ModuleDefinition("ok", "x", "d".repeat(101), ModuleSide.BOTH, true, null));
        assertThrows(IllegalArgumentException.class, () -> SettingDefinition.integer("bad.default", "homes", 99, 1, 5, null, "d"));
    }
}
