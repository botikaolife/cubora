package com.mcserver.discordbot.settings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mcserver.discordbot.db.Database;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** MAJOR-IV: built-in and own profiles, planning, applying and undoing. */
class ProfileServiceTest {

    private Database db;
    private ModuleRegistry registry;
    private SettingsService settings;
    private ModuleManager manager;
    private Map<String, SettingsAdminTest.Fake> fakes;
    private ProfileService profiles;

    @BeforeEach
    void setUp() {
        db = Database.openInMemory();
        registry = ModuleCatalog.defaults();
        settings = new SettingsService(registry, new ModuleSettingsStore(db), new SettingsServiceTest.MapConfig(), m -> { }, () -> 1L);
        settings.load();
        manager = new ModuleManager(registry, settings, m -> { });
        fakes = new HashMap<>();
        for (ModuleDefinition m : registry.modules()) {
            if (m.side() != ModuleSide.MINECRAFT) continue;
            fakes.put(m.id(), new SettingsAdminTest.Fake());
            manager.bind(m.id(), fakes.get(m.id()));
        }
        manager.start(ModuleSide.MINECRAFT);
        profiles = new ProfileService(new SettingsAdmin(settings, manager, m -> { }), settings, new ProfileStore(db), () -> 100L);
    }

    @AfterEach
    void tearDown() {
        db.close();
    }

    private boolean running(String id) {
        return manager.state(id) == ModuleManager.State.RUNNING;
    }

    @Test
    void theBuiltInProfilesAreValidAndCoverEveryPromisedMode() {
        assertEquals(List.of(), BuiltInProfiles.validate(registry));
        List<String> ids = profiles.list().stream().map(l -> l.profile().id()).toList();
        assertEquals(List.of("friends", "creator", "lifesteal", "survival", "hardcore", "creative", "factions", "skyblock", "prison",
                "minigames", "events", "roleplay", "vanilla", "custom").stream().sorted().toList(), ids.stream().sorted().toList());
    }

    @Test
    void everyBuiltInProfileCanBeAppliedOverAnyOtherAndThenMatches() {
        for (ProfileService.Listing l : profiles.list()) {
            String id = l.profile().id();
            ProfileService.Plan plan = profiles.plan(id);
            assertEquals(List.of(), plan.problems(), id);
            assertEquals(List.of(), profiles.apply(plan, "Alex").failed(), id);
            assertEquals(List.of(), profiles.plan(id).changes(), id + " matches after applying");
        }
    }

    @Test
    void aPreviewChangesNothingAndApplyingReallyStartsAndStopsModules() {
        ProfileService.Plan plan = profiles.plan("lifesteal");
        assertFalse(running("hearts"));
        assertTrue(plan.changes().stream().anyMatch(c -> c.key().equals("hearts.enabled")));
        assertTrue(profiles.apply(plan, "Alex").ok());
        assertTrue(running("hearts"));
        assertEquals("lifesteal", profiles.lastApply().profile());
        assertTrue(profiles.apply(profiles.plan("hardcore"), "Alex").ok(), "switching off comes before switching on, so the conflict never appears");
        assertFalse(running("hearts"));
        assertTrue(running("hardcore"));
    }

    @Test
    void aPlanThatIsOutOfDateIsRefused() {
        ProfileService.Plan plan = profiles.plan("lifesteal");
        ProfileService.Change first = plan.changes().get(0);
        settings.set(first.key(), first.to(), "Sam");
        assertThrows(SettingException.class, () -> profiles.apply(plan, "Alex"));
        assertFalse(running("hearts"));
    }

    @Test
    void aPlanWithAConflictOrAMissingRequirementIsRefused() {
        profiles.copy("custom", "mine", null, "Alex");
        profiles.edit("mine", "hearts", "on", "Alex");
        profiles.edit("mine", "hardcore", "on", "Alex");
        ProfileService.Plan both = profiles.plan("mine");
        assertTrue(both.problems().stream().anyMatch(p -> p.contains("cannot run together")), both.problems().toString());
        assertThrows(SettingException.class, () -> profiles.apply(both, "Alex"));
        profiles.edit("mine", "hardcore", "off", "Alex");
        profiles.edit("mine", "economy", "off", "Alex");
        profiles.edit("mine", "bank", "on", "Alex");
        assertTrue(profiles.plan("mine").problems().stream().anyMatch(p -> p.contains("needs")));
        assertNull(profiles.lastApply(), "nothing was recorded");
    }

    @Test
    void undoRestoresEverythingExceptWhatChangedSince() {
        Map<String, String> before = profiles.currentValues();
        settings.set("hearts.max", "33", "Sam");
        profiles.copy("lifesteal", "mine", "Mine", "Alex");
        profiles.edit("mine", "hearts.max", "25", "Alex");
        profiles.edit("mine", "hearts.steal", "3", "Alex");
        assertTrue(profiles.apply(profiles.plan("mine"), "Alex").ok());
        settings.set("hearts.steal", "5", "Sam");
        ProfileService.Outcome out = profiles.undo("Alex");
        assertTrue(out.ok(), out.failed().toString());
        assertEquals(List.of("hearts.steal"), out.kept());
        assertEquals("33", settings.get("hearts.max"), "the owner's own value is back");
        assertEquals("5", settings.get("hearts.steal"));
        assertFalse(running("hearts"));
        assertNull(settings.stored("hearts.enabled"), "a value that was never set is unset again");
        Map<String, String> after = new HashMap<>(profiles.currentValues());
        after.put("hearts.max", before.get("hearts.max"));
        after.put("hearts.steal", before.get("hearts.steal"));
        assertEquals(before, after);
        assertNull(profiles.lastApply());
        assertThrows(SettingException.class, () -> profiles.undo("Alex"));
    }

    @Test
    void aModuleThatFailsToStartIsReportedAndCanStillBeUndone() {
        fakes.get("hearts").failEnable = true;
        ProfileService.Outcome out = profiles.apply(profiles.plan("lifesteal"), "Alex");
        assertFalse(out.ok());
        assertTrue(out.failed().get(0).startsWith("hearts.enabled"), out.failed().toString());
        assertTrue(profiles.undo("Alex").ok());
    }

    @Test
    void ownProfilesAreVersionedAndBuiltInOnesCannotChange() {
        assertThrows(SettingException.class, () -> profiles.edit("lifesteal", "hearts.max", "30", "Alex"));
        assertThrows(SettingException.class, () -> profiles.delete("lifesteal"));
        assertThrows(SettingException.class, () -> profiles.copy("lifesteal", "survival", null, "Alex"), "the id is taken");
        assertThrows(SettingException.class, () -> profiles.copy("lifesteal", "../x", null, "Alex"));
        profiles.copy("lifesteal", "mine", "Mine", "Alex");
        String original = profiles.get("mine").profile().values().get("hearts.max");
        assertEquals(2, profiles.edit("mine", "hearts.max", "44", "Alex"));
        assertThrows(SettingException.class, () -> profiles.edit("mine", "hearts.max", "1000", "Alex"), "values are validated");
        assertThrows(SettingException.class, () -> profiles.edit("mine", "nope.nope", "1", "Alex"));
        assertEquals(2, profiles.versions("mine").size());
        assertEquals(3, profiles.revert("mine", 1, "Alex"));
        assertEquals(original, profiles.get("mine").profile().values().get("hearts.max"));
        profiles.delete("mine");
        assertThrows(SettingException.class, () -> profiles.get("mine"));
    }

    @Test
    void aFileSurvivesExportAndImportAndSaysWhatItLeftOut() {
        profiles.capture("now", "As it is", "Alex");
        String text = profiles.export("now");
        assertEquals(1, profiles.importText(text, "again", "Alex").revision());
        assertEquals(List.of(), profiles.compare("now", "again"));
        assertEquals(List.of(), profiles.compare("again", "current"));
        ProfileCodec.Decoded d = ProfileCodec.decode(text.replace("hearts.max", "hearts.unknown"), registry);
        assertEquals(1, d.skipped().size(), d.skipped().toString());
    }

    @Test
    void damagedOrHostileFilesAreRefused() {
        for (String bad : List.of("", "just text", "- a\n- b", "format: 99\nid: x\n", "!!javax.script.ScriptEngineManager [x]", "a".repeat(ProfileCodec.MAX_CHARS + 1))) {
            assertThrows(SettingException.class, () -> profiles.importText(bad, "x", "Alex"), bad.length() > 40 ? "long" : bad);
        }
    }

    @Test
    void liveStateAndDiscordSettingsAreNotPartOfAProfile() {
        List<String> keys = new ArrayList<>(profiles.currentValues().keySet());
        for (String key : List.of("hearts.season", "hardcore.season", "seasons.season", "staff.maintenance-mode", "leveling.enabled")) assertFalse(keys.contains(key), key);
    }

    @Test
    void conflictingModulesCannotBeSwitchedOnTogether() {
        assertTrue(manager.setEnabled("factions", true, "Alex").ok());
        ModuleManager.Result r = manager.setEnabled("claims", true, "Alex");
        assertFalse(r.ok());
        assertTrue(r.message().contains("cannot run together with"), r.message());
        assertFalse(running("claims"));
        assertEquals(List.of("claims"), registry.conflicts("factions"));
        assertEquals(List.of("factions"), registry.conflicts("claims"));
    }
}
