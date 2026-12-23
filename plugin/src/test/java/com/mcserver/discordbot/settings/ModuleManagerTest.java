package com.mcserver.discordbot.settings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mcserver.discordbot.db.Database;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ModuleManagerTest {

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
        registry.register(new ModuleDefinition("a", "Alpha", "First.", ModuleSide.MINECRAFT, true, "gameplay.a.enabled"));
        registry.register(new ModuleDefinition("b", "Beta", "Second.", ModuleSide.DISCORD, true, null));
        registry.register(new ModuleDefinition("c", "Gamma", "Third.", ModuleSide.BOTH, false, null));
        settings = new SettingsService(registry, new ModuleSettingsStore(db), config, warnings::add, () -> 5L);
        settings.load();
        manager = new ModuleManager(registry, settings, warnings::add);
    }

    @AfterEach
    void tearDown() {
        db.close();
    }

    private void bindAll() {
        manager.bind("a", recording("a"));
        manager.bind("b", recording("b"));
        manager.bind("c", recording("c"));
    }

    @Test
    void startEnablesOnlyEnabledModulesInRegistrationOrder() {
        bindAll();
        manager.start();
        assertEquals(List.of("+a", "+b"), log);
        assertTrue(manager.isRunning("a"));
        assertEquals(ModuleManager.State.DISABLED, manager.state("c"));
    }

    @Test
    void configFileSwitchKeepsAModuleOffAtStartup() {
        config.values.put("gameplay.a.enabled", "false");
        bindAll();
        manager.start();
        assertEquals(List.of("+b"), log);
    }

    @Test
    void shutdownStopsRunningModulesInReverse() {
        bindAll();
        manager.start();
        log.clear();
        manager.shutdown();
        assertEquals(List.of("-b", "-a"), log);
        assertFalse(manager.isRunning("a"));
    }

    @Test
    void oneFailingModuleDoesNotStopTheOthers() {
        manager.bind("a", new ModuleLifecycle() {
            @Override public void enable() throws Exception { throw new IllegalStateException("boom"); }
            @Override public void disable() { }
        });
        manager.bind("b", recording("b"));
        manager.start();
        assertEquals(ModuleManager.State.FAILED, manager.state("a"));
        assertTrue(manager.isRunning("b"));
        assertEquals(1, warnings.size());
        assertTrue(warnings.get(0).contains("boom"));
    }

    @Test
    void switchingOffAtRuntimeStopsAndPersistsWithoutTouchingData() {
        bindAll();
        manager.start();
        log.clear();
        db.update("CREATE TABLE module_data_probe (v TEXT)");
        db.update("INSERT INTO module_data_probe VALUES ('keep me')");

        ModuleManager.Result off = manager.setEnabled("a", false, "admin");
        assertTrue(off.ok());
        assertEquals(List.of("-a"), log);
        assertFalse(manager.isRunning("a"));
        assertEquals("false", settings.stored("a.enabled"));
        assertEquals("keep me", db.queryOne("SELECT v FROM module_data_probe", r -> r.getString(1)));

        // A fresh start (server restart) leaves it off.
        ModuleManager restarted = new ModuleManager(registry, settings, warnings::add);
        restarted.bind("a", recording("a2"));
        restarted.start();
        assertFalse(log.contains("+a2"));
    }

    @Test
    void switchingOnAtRuntimeStartsAndPersists() {
        bindAll();
        manager.start();
        log.clear();
        ModuleManager.Result on = manager.setEnabled("c", true, "admin");
        assertTrue(on.ok());
        assertEquals(List.of("+c"), log);
        assertTrue(settings.isModuleEnabled("c"));
        assertEquals(ModuleManager.State.RUNNING, manager.state("c"));
    }

    @Test
    void failedStartRevertsTheStoredChoice() {
        manager.bind("c", new ModuleLifecycle() {
            @Override public void enable() throws Exception { throw new Exception("no table"); }
            @Override public void disable() { }
        });
        manager.start();
        ModuleManager.Result r = manager.setEnabled("c", true, "admin");
        assertFalse(r.ok());
        assertFalse(settings.isModuleEnabled("c"));
        assertEquals(null, settings.stored("c.enabled"));
        assertEquals(ModuleManager.State.FAILED, manager.state("c"));
    }

    @Test
    void failedStartKeepsAnEarlierStoredValue() {
        settings.set("c.enabled", "false", "old");
        manager.bind("c", new ModuleLifecycle() {
            @Override public void enable() throws Exception { throw new Exception("nope"); }
            @Override public void disable() { }
        });
        assertFalse(manager.setEnabled("c", true, "admin").ok());
        assertEquals("false", settings.stored("c.enabled"));
    }

    @Test
    void repeatAndUnknownRequestsAreHarmless() {
        bindAll();
        manager.start();
        log.clear();
        assertTrue(manager.setEnabled("a", true, "x").ok());
        assertTrue(manager.setEnabled("c", false, "x").ok());
        assertFalse(manager.setEnabled("zzz", true, "x").ok());
        assertEquals(List.of(), log);
        assertThrows(IllegalStateException.class, () -> manager.bind("zzz", recording("z")));
        assertThrows(IllegalStateException.class, () -> manager.bind("a", recording("a")));
    }

    @Test
    void registeredButUnboundModuleCannotBeSwitched() {
        manager.bind("a", recording("a"));
        ModuleManager.Result r = manager.setEnabled("b", true, "x");
        assertFalse(r.ok());
        assertEquals(null, settings.stored("b.enabled"));
    }

    @Test
    void failingDisableIsLoggedNotThrown() {
        manager.bind("a", new ModuleLifecycle() {
            @Override public void enable() { }
            @Override public void disable() throws Exception { throw new Exception("stuck"); }
        });
        manager.start();
        assertTrue(manager.setEnabled("a", false, "x").ok());
        assertEquals(ModuleManager.State.FAILED, manager.state("a"));
        assertEquals("false", settings.stored("a.enabled"));
        assertEquals(1, warnings.size());
    }

    @Test
    void reconcileStopsAndStartsModulesAfterAConfigFileChange() {
        bindAll();
        manager.start();
        log.clear();

        config.values.put("gameplay.a.enabled", "false"); // as if config.yml was edited and reloaded
        manager.reconcile();
        assertEquals(List.of("-a"), log);
        assertFalse(manager.isRunning("a"));

        log.clear();
        config.values.put("gameplay.a.enabled", "true");
        manager.reconcile();
        assertEquals(List.of("+a"), log);
        assertTrue(manager.isRunning("a"));
    }

    @Test
    void reconcileLeavesCorrectModulesAloneAndRetriesFailedOnes() {
        int[] attempts = {0};
        manager.bind("a", new ModuleLifecycle() {
            @Override public void enable() throws Exception { if (attempts[0]++ == 0) throw new Exception("first try"); log.add("+a"); }
            @Override public void disable() { }
        });
        manager.bind("b", recording("b"));
        manager.start();
        assertEquals(ModuleManager.State.FAILED, manager.state("a"));
        log.clear();

        manager.reconcile();
        assertEquals(List.of("+a"), log); // a retried and now runs; b untouched
        assertTrue(manager.isRunning("a"));
        assertTrue(manager.isRunning("b"));
    }

    @Test
    void reconcileIgnoresUnboundModules() {
        manager.bind("b", recording("b"));
        manager.start();
        log.clear();
        manager.reconcile();
        assertTrue(log.isEmpty());
    }

    @Test
    void startBySideOnlyStartsThatSideAndIsRepeatable() {
        bindAll();
        manager.start(ModuleSide.MINECRAFT);
        assertEquals(List.of("+a"), log);
        assertEquals(ModuleManager.State.DISABLED, manager.state("b"));

        manager.start(ModuleSide.DISCORD);
        assertEquals(List.of("+a", "+b"), log);

        manager.start(ModuleSide.MINECRAFT); // a is already running: not enabled twice
        assertEquals(List.of("+a", "+b"), log);
        assertThrows(IllegalArgumentException.class, () -> manager.start((ModuleSide) null));
    }

    @Test
    void startBySideRespectsTheSwitchAndSkipsOffModules() {
        config.values.put("gameplay.a.enabled", "false");
        bindAll();
        manager.start(ModuleSide.MINECRAFT);
        assertTrue(log.isEmpty());
        manager.start(ModuleSide.BOTH); // c is off by default
        assertTrue(log.isEmpty());
    }

    @Test
    void stateListenersHearRealChangesOnlyAndCannotBreakTheManager() {
        List<String> changes = new ArrayList<>();
        manager.onStateChange((id, state) -> changes.add(id + "=" + state));
        manager.onStateChange((id, state) -> { throw new IllegalStateException("boom"); });
        bindAll();
        assertTrue(changes.isEmpty(), "binding is not a state change");

        manager.start();
        assertEquals(List.of("a=RUNNING", "b=RUNNING"), changes);

        changes.clear();
        assertTrue(manager.setEnabled("a", true, "Alex").ok()); // already on: no change, no event
        assertTrue(changes.isEmpty());

        assertTrue(manager.setEnabled("a", false, "Alex").ok());
        assertEquals(List.of("a=DISABLED"), changes);
        assertFalse(manager.isRunning("a"), "a throwing listener must not undo the switch");
        assertTrue(warnings.stream().anyMatch(w -> w.contains("listener failed")), warnings.toString());
    }
}
