package com.mcserver.discordbot.settings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mcserver.discordbot.config.ConfigSource;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The logic behind /settings (menu and command). Uses an in-memory store, so it needs no SQLite. */
class SettingsAdminTest {

    static final class MapConfig implements ConfigSource {
        final Map<String, String> values = new HashMap<>();

        @Override public String getString(String path, String def) { return values.getOrDefault(path, def); }
        @Override public boolean getBoolean(String path, boolean def) { return values.containsKey(path) ? Boolean.parseBoolean(values.get(path)) : def; }
        @Override public long getLong(String path, long def) { return values.containsKey(path) ? Long.parseLong(values.get(path)) : def; }
        @Override public List<String> getStringList(String path) { return List.of(); }
    }

    static final class MemStore extends ModuleSettingsStore {
        final Map<String, String> rows = new HashMap<>();
        boolean failWrites;

        MemStore() { super(null); }

        @Override public Map<String, String> loadAll() { return new HashMap<>(rows); }
        @Override public void put(String key, String value, String actor, long now) {
            if (failWrites) throw new RuntimeException("disk full");
            rows.put(key, value);
        }
        @Override public void delete(String key) { rows.remove(key); }
        @Override public String updatedBy(String key) { return rows.containsKey(key) ? "test" : null; }
    }

    static final class Fake implements ModuleLifecycle {
        int enabled;
        int disabled;
        boolean failEnable;

        @Override public void enable() throws Exception {
            if (failEnable) throw new Exception("boom");
            enabled++;
        }
        @Override public void disable() { disabled++; }
    }

    private MapConfig config;
    private MemStore store;
    private SettingsService settings;
    private ModuleManager manager;
    private SettingsAdmin admin;
    private Fake homes;
    private Fake chat;
    private List<String> warnings;

    @BeforeEach
    void setUp() {
        config = new MapConfig();
        store = new MemStore();
        warnings = new ArrayList<>();
        ModuleRegistry registry = new ModuleRegistry();
        registry.register(new ModuleDefinition("homes", "Homes", "Personal homes.", ModuleSide.MINECRAFT, true, "gameplay.homes.enabled"));
        registry.register(new ModuleDefinition("chat", "Chat", "Chat things.", ModuleSide.DISCORD, true, null));
        registry.register(new ModuleDefinition("ghost", "Ghost", "Never bound.", ModuleSide.DISCORD, true, null));
        registry.define(SettingDefinition.integer("chat.xp", "chat", 15, 1, 1000, null, "XP per message."));
        registry.define(SettingDefinition.integer("chat.cooldown", "chat", 60, 0, 86400, null, "Seconds between XP."));
        registry.define(SettingDefinition.bool("chat.pings", "chat", true, null, "Ping on level up."));
        registry.define(SettingDefinition.string("chat.prefix", "chat", "[L]", 8, null, "Level prefix."));
        settings = new SettingsService(registry, store, config, warnings::add, () -> 1000L);
        settings.load();
        manager = new ModuleManager(registry, settings, warnings::add);
        homes = new Fake();
        chat = new Fake();
        manager.bind("homes", homes);
        manager.bind("chat", chat);
        manager.start();
        admin = new SettingsAdmin(settings, manager, warnings::add);
    }

    // ---- step math ----

    @Test
    void unitGrowsWithTheRange() {
        assertEquals(1, SettingsAdmin.unit(settings.registry().setting("chat.xp")));
        assertEquals(100, SettingsAdmin.unit(settings.registry().setting("chat.cooldown")));
        assertEquals(1, SettingsAdmin.unit(SettingDefinition.integer("a.b", "chat", 1, 1, 50, null, "x")));
    }

    @Test
    void stepMovesByUnitOrTenUnitsAndStaysInRange() {
        SettingDefinition xp = settings.registry().setting("chat.xp");
        assertEquals(16, SettingsAdmin.step(xp, 15, 1, false));
        assertEquals(25, SettingsAdmin.step(xp, 15, 1, true));
        assertEquals(14, SettingsAdmin.step(xp, 15, -1, false));
        assertEquals(1, SettingsAdmin.step(xp, 5, -1, true));
        assertEquals(1000, SettingsAdmin.step(xp, 995, 1, true));
    }

    // ---- reading ----

    @Test
    void modulesShowStatusAndSource() {
        Map<String, SettingsAdmin.ModuleRow> rows = new HashMap<>();
        for (SettingsAdmin.ModuleRow r : admin.modules()) rows.put(r.module().id(), r);
        assertEquals(SettingsAdmin.Status.ON, rows.get("homes").status());
        assertEquals(SettingsService.Source.DEFAULT, rows.get("homes").source());
        assertEquals(0, rows.get("homes").extraSettings());
        assertEquals(4, rows.get("chat").extraSettings());
        assertEquals(SettingsAdmin.Status.UNAVAILABLE, rows.get("ghost").status());

        admin.set("homes.enabled", "off", "tester");
        assertEquals(SettingsAdmin.Status.OFF, admin.row("homes").status());
        assertEquals(SettingsService.Source.STORED, admin.row("homes").source());
        assertNull(admin.row("nope"));
    }

    @Test
    void failedStartShowsAsFailedOnlyWhileTheSwitchIsOn() {
        Fake bad = new Fake();
        bad.failEnable = true;
        ModuleRegistry r = new ModuleRegistry();
        r.register(new ModuleDefinition("bad", "Bad", "Fails.", ModuleSide.MINECRAFT, true, null));
        SettingsService s = new SettingsService(r, new MemStore(), new MapConfig(), warnings::add, () -> 1L);
        s.load();
        ModuleManager m = new ModuleManager(r, s, warnings::add);
        m.bind("bad", bad);
        m.start();
        SettingsAdmin a = new SettingsAdmin(s, m, warnings::add);
        assertEquals(SettingsAdmin.Status.FAILED, a.row("bad").status());
        assertEquals(SettingsAdmin.Status.OFF, offState(a, "bad"));
    }

    private static SettingsAdmin.Status offState(SettingsAdmin a, String id) {
        a.set(id + ".enabled", "off", "t");
        return a.row(id).status();
    }

    @Test
    void settingsOfSkipsTheSwitchAndKeepsOrder() {
        List<SettingsAdmin.SettingRow> rows = admin.settingsOf("chat");
        assertEquals(List.of("chat.xp", "chat.cooldown", "chat.pings", "chat.prefix"),
                rows.stream().map(r -> r.def().key()).toList());
        assertTrue(admin.settingsOf("nope").isEmpty());
        assertTrue(admin.settingsOf("homes").isEmpty());
    }

    @Test
    void describeListsEveryModuleOrOne() {
        List<String> all = admin.describe(null);
        assertTrue(all.get(0).startsWith("Homes (homes): on [default]"));
        assertTrue(all.stream().anyMatch(l -> l.contains("chat.xp = 15 [default; default 15; 1 to 1000]")));
        assertTrue(all.stream().anyMatch(l -> l.startsWith("Ghost (ghost): not available right now")));
        List<String> one = admin.describe("CHAT");
        assertEquals(5, one.size());
        SettingException e = assertThrows(SettingException.class, () -> admin.describe("nope"));
        assertTrue(e.getMessage().contains("homes, chat, ghost"));
    }

    // ---- set ----

    @Test
    void setAcceptsAllThreeTypesAndPersists() {
        assertTrue(admin.set("chat.xp", "40", "tester").ok());
        assertEquals(40, settings.getInt("chat.xp"));
        assertEquals("40", store.rows.get("chat.xp"));
        ModuleManager.Result pings = admin.set("chat.pings", "off", "tester");
        assertTrue(pings.ok());
        assertEquals("chat.pings is now off.", pings.message());
        assertTrue(admin.set("chat.prefix", "[VIP]", "tester").ok());
        assertEquals("[VIP]", settings.get("chat.prefix"));
    }

    @Test
    void setRejectsBadInputAndChangesNothing() {
        assertFalse(admin.set("nope.key", "1", "t").ok());
        ModuleManager.Result tooBig = admin.set("chat.xp", "5000", "t");
        assertFalse(tooBig.ok());
        assertTrue(tooBig.message().contains("between 1 and 1000"));
        assertFalse(admin.set("chat.xp", "lots", "t").ok());
        assertFalse(admin.set("chat.pings", "maybe", "t").ok());
        assertFalse(admin.set("chat.prefix", "far too long for eight", "t").ok());
        assertEquals(15, settings.getInt("chat.xp"));
        assertTrue(store.rows.isEmpty());
    }

    @Test
    void setOnASwitchStartsAndStopsTheModule() {
        assertEquals(1, homes.enabled);
        assertTrue(admin.set("homes.enabled", "off", "t").ok());
        assertEquals(1, homes.disabled);
        assertFalse(settings.isModuleEnabled("homes"));
        assertTrue(admin.set("homes.enabled", "on", "t").ok());
        assertEquals(2, homes.enabled);
        assertFalse(admin.set("homes.enabled", "perhaps", "t").ok());
        assertEquals(2, homes.enabled);
    }

    @Test
    void unboundModuleCannotBeSwitchedAndStoresNothing() {
        ModuleManager.Result r = admin.set("ghost.enabled", "off", "t");
        assertFalse(r.ok());
        assertTrue(r.message().contains("not available"));
        assertNull(store.rows.get("ghost.enabled"));
    }

    @Test
    void aFailingStartRevertsTheStoredChoice() {
        admin.set("chat.enabled", "off", "t");
        chat.failEnable = true;
        ModuleManager.Result r = admin.set("chat.enabled", "on", "t");
        assertFalse(r.ok());
        assertEquals("false", store.rows.get("chat.enabled"));
    }

    @Test
    void aDatabaseFailureIsReportedAndLoggedNotThrown() {
        store.failWrites = true;
        ModuleManager.Result r = admin.set("chat.xp", "30", "t");
        assertFalse(r.ok());
        assertTrue(r.message().contains("Nothing was changed"));
        assertEquals(15, settings.getInt("chat.xp"));
        assertEquals(1, warnings.size());
    }

    // ---- adjust ----

    @Test
    void adjustFlipsOnOffValuesAndModuleSwitches() {
        assertTrue(admin.adjust("chat.pings", 0, false, "t").ok());
        assertFalse(settings.getBoolean("chat.pings"));
        assertTrue(admin.adjust("chat.pings", 0, false, "t").ok());
        assertTrue(settings.getBoolean("chat.pings"));
        assertTrue(admin.adjust("homes.enabled", 0, false, "t").ok());
        assertEquals(1, homes.disabled);
    }

    @Test
    void adjustMovesNumbersAndStopsAtTheLimits() {
        assertTrue(admin.adjust("chat.xp", 1, false, "t").ok());
        assertEquals(16, settings.getInt("chat.xp"));
        assertTrue(admin.adjust("chat.xp", -1, true, "t").ok());
        assertEquals(6, settings.getInt("chat.xp"));
        assertTrue(admin.adjust("chat.xp", -1, true, "t").ok());
        assertEquals(1, settings.getInt("chat.xp"));
        ModuleManager.Result atMin = admin.adjust("chat.xp", -1, false, "t");
        assertFalse(atMin.ok());
        assertTrue(atMin.message().contains("lowest"));
        assertEquals("1", store.rows.get("chat.xp"));
    }

    @Test
    void adjustNeverEditsTextAndNeverTouchesUnknownKeys() {
        ModuleManager.Result text = admin.adjust("chat.prefix", 1, false, "t");
        assertFalse(text.ok());
        assertTrue(text.message().contains("/settings set chat.prefix"));
        assertFalse(admin.adjust("nope", 1, false, "t").ok());
        assertTrue(store.rows.isEmpty());
    }

    // ---- reset ----

    @Test
    void resetRemovesTheInGameValue() {
        admin.set("chat.xp", "99", "t");
        ModuleManager.Result r = admin.reset("chat.xp", "t");
        assertTrue(r.ok());
        assertEquals(15, settings.getInt("chat.xp"));
        assertTrue(store.rows.isEmpty());
        assertTrue(r.message().contains("default"));
    }

    @Test
    void resetWithNothingStoredSaysSoAndChangesNothing() {
        ModuleManager.Result r = admin.reset("chat.xp", "t");
        assertTrue(r.ok());
        assertTrue(r.message().contains("no in-game value"));
        assertFalse(admin.reset("nope", "t").ok());
    }

    @Test
    void resettingASwitchFollowsConfigYmlAndStopsOrStartsTheModule() {
        config.values.put("gameplay.homes.enabled", "false");
        manager.reconcile();
        assertEquals(1, homes.disabled);
        admin.set("homes.enabled", "on", "t");
        assertEquals(2, homes.enabled);

        ModuleManager.Result r = admin.reset("homes.enabled", "t");
        assertTrue(r.ok());
        assertTrue(r.message().contains("from config.yml"));
        assertFalse(settings.isModuleEnabled("homes"));
        assertEquals(2, homes.disabled);
    }

    @Test
    void resettingASwitchThatCannotStartKeepsTheInGameValue() {
        admin.set("chat.enabled", "off", "t");
        chat.failEnable = true;
        ModuleManager.Result r = admin.reset("chat.enabled", "t");
        assertFalse(r.ok());
        assertEquals("false", store.rows.get("chat.enabled"));
        assertFalse(settings.isModuleEnabled("chat"));
        assertNotNull(r.message());
    }

    // ---- labels ----

    @Test
    void displayHelpers() {
        SettingDefinition pings = settings.registry().setting("chat.pings");
        SettingDefinition prefix = settings.registry().setting("chat.prefix");
        assertEquals("on", SettingsAdmin.displayValue(pings, "true"));
        assertEquals("(empty)", SettingsAdmin.displayValue(prefix, ""));
        assertEquals("on or off", SettingsAdmin.rangeText(pings));
        assertEquals("up to 8 characters", SettingsAdmin.rangeText(prefix));
        assertEquals("set in-game", SettingsAdmin.sourceLabel(SettingsService.Source.STORED));
    }
}
