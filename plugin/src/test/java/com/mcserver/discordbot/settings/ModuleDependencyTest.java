package com.mcserver.discordbot.settings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mcserver.discordbot.db.Database;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** BETA-01: declared module dependencies, validated when switching and when starting. */
class ModuleDependencyTest {

    private Database db;
    private SettingsServiceTest.MapConfig config;
    private ModuleRegistry registry;
    private SettingsService settings;
    private ModuleManager manager;
    private List<String> log;
    private List<String> warnings;

    private ModuleLifecycle recording(String id) {
        return new ModuleLifecycle() {
            @Override public void enable() { log.add("+" + id); }
            @Override public void disable() { log.add("-" + id); }
        };
    }

    @BeforeEach
    void setUp() {
        db = Database.openInMemory();
        config = new SettingsServiceTest.MapConfig();
        log = new ArrayList<>();
        warnings = new ArrayList<>();
        registry = new ModuleRegistry();
        registry.register(new ModuleDefinition("base", "Base", "Needed.", ModuleSide.MINECRAFT, true, "gameplay.base.enabled"));
        registry.register(new ModuleDefinition("addon", "Addon", "Needs base.", ModuleSide.MINECRAFT, true, null));
        registry.register(new ModuleDefinition("extra", "Extra", "Works better with base.", ModuleSide.MINECRAFT, true, null));
        registry.requires("addon", "base");
        registry.suggests("extra", "base");
        settings = new SettingsService(registry, new ModuleSettingsStore(db), config, warnings::add, () -> 5L);
        settings.load();
        manager = new ModuleManager(registry, settings, warnings::add);
        for (String id : List.of("base", "addon", "extra")) manager.bind(id, recording(id));
    }

    @AfterEach
    void tearDown() {
        db.close();
    }

    @Test
    void aRequirementMustBeRegisteredFirstAndCannotBeItself() {
        ModuleRegistry r = new ModuleRegistry();
        r.register(new ModuleDefinition("x", "X", "X.", ModuleSide.MINECRAFT, true, null));
        r.register(new ModuleDefinition("y", "Y", "Y.", ModuleSide.MINECRAFT, true, null));
        assertThrows(IllegalStateException.class, () -> r.requires("x", "y"), "y is registered after x");
        assertThrows(IllegalStateException.class, () -> r.requires("x", "x"));
        assertThrows(IllegalStateException.class, () -> r.requires("x", "nope"));
        r.requires("y", "x");
        assertEquals(List.of("y"), r.dependents("x"));
        r.suggests("x", "y"); // a suggestion may point either way
        assertEquals(List.of("y"), r.suggestions("x"));
    }

    @Test
    void enablingWithoutTheRequirementIsRefusedAndNothingIsStored() {
        settings.set("base.enabled", "off", "t");
        settings.set("addon.enabled", "off", "t");
        manager.start();
        ModuleManager.Result r = manager.setEnabled("addon", true, "t");
        assertFalse(r.ok());
        assertTrue(r.message().contains("Addon needs Base"), r.message());
        assertTrue(r.message().contains("/settings set base.enabled on"), r.message());
        assertFalse(settings.isModuleEnabled("addon"));
        assertFalse(manager.isRunning("addon"));
    }

    @Test
    void disablingWhatARunningModuleNeedsIsRefused() {
        manager.start();
        ModuleManager.Result r = manager.setEnabled("base", false, "t");
        assertFalse(r.ok());
        assertTrue(r.message().contains("Addon needs Base"), r.message());
        assertTrue(manager.isRunning("base"));
        assertTrue(settings.isModuleEnabled("base"));
        // After the dependent is off, the switch works and data is untouched.
        assertTrue(manager.setEnabled("addon", false, "t").ok());
        assertTrue(manager.setEnabled("base", false, "t").ok());
        assertFalse(manager.isRunning("base"));
    }

    @Test
    void startLeavesADependentOffWithAReasonWhenItsRequirementIsOff() {
        settings.set("base.enabled", "off", "t");
        manager.start();
        assertEquals(ModuleManager.State.FAILED, manager.state("addon"));
        assertTrue(manager.reason("addon").contains("needs Base"), manager.reason("addon"));
        assertTrue(manager.isRunning("extra"), "a suggestion never blocks");
        assertTrue(warnings.stream().anyMatch(w -> w.contains("addon was not started")), warnings.toString());
    }

    @Test
    void reconcileStopsTheDependentFirstThenStartsInOrder() {
        manager.start();
        log.clear();
        config.values.put("gameplay.base.enabled", "false");
        manager.reconcile();
        assertEquals(List.of("-addon", "-base"), log);
        assertEquals(ModuleManager.State.FAILED, manager.state("addon"), "addon is still wanted but blocked");
        log.clear();
        config.values.put("gameplay.base.enabled", "true");
        manager.reconcile();
        assertEquals(List.of("+base", "+addon"), log);
        assertNull(manager.reason("addon"));
    }

    @Test
    void overviewNamesNeedsSuggestionsDependentsAndCommands() {
        manager.start();
        SettingsAdmin admin = new SettingsAdmin(settings, manager, warnings::add);
        admin.commandLookup(id -> id.equals("addon") ? List.of("addon", "addonlist") : List.of());
        List<String> addon = admin.describe("addon");
        assertTrue(addon.contains("  Needs: Base (base)."), addon.toString());
        assertTrue(addon.contains("  Commands: /addon, /addonlist."), addon.toString());
        assertTrue(admin.describe("base").contains("  Needed by: Addon (addon)."));
        assertTrue(admin.describe("extra").contains("  Works better with: Base (base)."));
    }
}
