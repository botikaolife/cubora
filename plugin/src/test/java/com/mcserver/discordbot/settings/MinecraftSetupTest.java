package com.mcserver.discordbot.settings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The logic behind the Minecraft /setup wizard, on the real module catalog with in-memory stores. */
class MinecraftSetupTest {

    static final class MemState extends SetupStateStore {
        final Map<String, Entry> rows = new HashMap<>();
        boolean failWrites;
        boolean failReads;

        MemState() { super(null); }

        @Override public Map<String, Entry> loadAll() {
            if (failReads) throw new RuntimeException("unreadable");
            return new HashMap<>(rows);
        }
        @Override public void put(String key, String value, String actor, long now) {
            if (failWrites) throw new RuntimeException("disk full");
            rows.put(key, new Entry(value, now, actor));
        }
        @Override public void delete(String key) { rows.remove(key); }
    }

    /** Minecraft modules in the catalog, and how many of them ship switched on. */
    private static final int MC_MODULES = 85;
    /** Which worlds there are is no question of a preset, so none switches the worlds module on. */
    private static final int WORLDS = 4;
    /** Pranks, hide among the sheep and own sounds are for those who ask for them: no preset switches them on. */
    private static final int PRANKS = 3;
    /** Every preset leaves password login as it is. */
    private static final int LOGIN = 1;
    /** Skins stay as they are, and nobody gets the old way of fighting or locked gear without asking. */
    private static final int LOOKS = 3;
    private static final int ON_BY_DEFAULT = 21;
    /** The modes; no setup preset turns them on, a profile does. */
    private static final int MODES = 8;
    /** The modules; presets leave them as they are. One of them, the API, ships switched on. */
    private static final int CONNECT = 9;

    private SettingsAdminTest.MapConfig config;
    private SettingsAdminTest.MemStore store;
    private MemState state;
    private SettingsService settings;
    private ModuleManager manager;
    private SettingsAdmin admin;
    private MinecraftSetup setup;
    private Map<String, SettingsAdminTest.Fake> fakes;
    private List<String> warnings;

    @BeforeEach
    void setUp() {
        config = new SettingsAdminTest.MapConfig();
        store = new SettingsAdminTest.MemStore();
        state = new MemState();
        warnings = new ArrayList<>();
        ModuleRegistry registry = ModuleCatalog.defaults();
        settings = new SettingsService(registry, store, config, warnings::add, () -> 1000L);
        settings.load();
        manager = new ModuleManager(registry, settings, warnings::add);
        fakes = new HashMap<>();
        for (ModuleDefinition m : registry.modules()) {
            if (m.side() != ModuleSide.MINECRAFT) continue;
            SettingsAdminTest.Fake fake = new SettingsAdminTest.Fake();
            fakes.put(m.id(), fake);
            manager.bind(m.id(), fake);
        }
        manager.start(ModuleSide.MINECRAFT);
        admin = new SettingsAdmin(settings, manager, warnings::add);
        setup = new MinecraftSetup(admin, state, () -> 5000L, warnings::add);
    }

    private boolean on(String id) {
        return settings.isModuleEnabled(id);
    }

    @Test
    void builtInPresetsOnlyNameKnownMinecraftModules() {
        assertEquals(List.of(), MinecraftSetup.validatePresets(ModuleCatalog.defaults()));
        assertEquals(List.of("keep", "full", "essentials", "protected", "minimal"),
                SetupPresets.all().stream().map(SetupPresets.Preset::id).toList());
    }

    @Test
    void validatePresetsReportsAnUnknownModule() {
        ModuleRegistry small = new ModuleRegistry();
        small.register(new ModuleDefinition("homes", "Homes", "Homes.", ModuleSide.MINECRAFT, true, null));
        List<String> problems = MinecraftSetup.validatePresets(small);
        assertTrue(problems.stream().anyMatch(p -> p.contains("unknown module warps")), problems.toString());
    }

    @Test
    void previewCoversOnlyMinecraftModules() {
        List<MinecraftSetup.Line> lines = setup.preview(setup.newDraft());
        assertEquals(MC_MODULES, lines.size());
        assertTrue(lines.stream().noneMatch(l -> l.module().id().equals("leveling") || l.module().id().equals("automod")));
        assertTrue(lines.stream().noneMatch(MinecraftSetup.Line::changes), "a new draft keeps what exists");
    }

    @Test
    void choosingAPresetSetsTargetsAndNothingChangesYet() {
        MinecraftSetup.Draft draft = setup.newDraft();
        setup.choose(draft, "minimal");
        Map<String, Boolean> target = new HashMap<>();
        for (MinecraftSetup.Line l : setup.preview(draft)) target.put(l.module().id(), l.target());
        assertTrue(target.get("homes"));
        assertTrue(target.get("spawn"));
        assertFalse(target.get("economy"));
        assertFalse(target.get("kits"));
        assertTrue(on("economy"), "preview alone must not change anything");
        assertEquals(0, fakes.get("economy").disabled);
    }

    @Test
    void unknownPresetIsRefusedWithTheList() {
        SettingException e = assertThrows(SettingException.class, () -> setup.choose(setup.newDraft(), "nope"));
        assertTrue(e.getMessage().contains("full, essentials, minimal") || e.getMessage().contains("keep, full"), e.getMessage());
    }

    @Test
    void applyActuallyStopsAndStartsModulesAndKeepsDataSettings() {
        MinecraftSetup.Draft draft = setup.newDraft();
        setup.choose(draft, "minimal");
        MinecraftSetup.Outcome out = setup.apply(draft, "Alex");
        assertTrue(out.completed(), out.toString());
        assertEquals(ON_BY_DEFAULT - 3, out.changed().size());
        assertEquals(MC_MODULES - (ON_BY_DEFAULT - 3), out.unchanged());
        assertEquals(List.of(), out.failed());
        assertFalse(on("economy"));
        assertEquals(1, fakes.get("economy").disabled);
        assertTrue(on("homes"));
        assertEquals("false", store.rows.get("economy.enabled"));
        // moving to a bigger preset starts the modules again
        MinecraftSetup.Draft again = setup.newDraft();
        setup.choose(again, "full");
        MinecraftSetup.Outcome back = setup.apply(again, "Alex");
        assertTrue(back.completed());
        assertEquals(MC_MODULES - MODES - CONNECT - WORLDS - PRANKS - LOGIN - LOOKS - 2, back.changed().size());
        assertTrue(on("economy"));
        assertEquals(2, fakes.get("economy").enabled, "started once at boot, once more by setup");
    }

    @Test
    void applyingTwiceChangesNothingTheSecondTime() {
        MinecraftSetup.Draft draft = setup.newDraft();
        setup.choose(draft, "essentials");
        assertEquals(4, setup.apply(draft, "Alex").changed().size());
        MinecraftSetup.Outcome second = setup.apply(draft, "Alex");
        assertEquals(0, second.changed().size());
        assertEquals(MC_MODULES, second.unchanged());
        assertTrue(second.completed());
    }

    @Test
    void togglingChangesOneModuleAndTogglingBackRemovesTheTweak() {
        MinecraftSetup.Draft draft = setup.newDraft();
        setup.choose(draft, "full");
        setup.toggle(draft, "economy");
        assertEquals(Map.of("economy", false), draft.tweaks());
        MinecraftSetup.Line economy = setup.preview(draft).stream().filter(l -> l.module().id().equals("economy")).findFirst().orElseThrow();
        assertFalse(economy.target());
        assertTrue(economy.tweaked());
        setup.toggle(draft, "economy");
        assertEquals(Map.of(), draft.tweaks());
    }

    @Test
    void choosingAnotherPresetDropsTweaks() {
        MinecraftSetup.Draft draft = setup.newDraft();
        setup.choose(draft, "full");
        setup.toggle(draft, "kits");
        setup.choose(draft, "essentials");
        assertEquals(Map.of(), draft.tweaks());
    }

    @Test
    void customRunIsRecordedAsCustom() {
        MinecraftSetup.Draft draft = setup.newDraft();
        setup.choose(draft, "full");
        setup.toggle(draft, "trade");
        assertTrue(setup.apply(draft, "Alex").completed());
        assertFalse(on("trade"));
        MinecraftSetup.Status status = setup.status();
        assertTrue(status.completed());
        assertEquals("custom", status.preset());
        assertEquals("Alex", status.by());
        assertEquals(5000L, status.at());
    }

    @Test
    void toggleRefusesDiscordAndUnknownModules() {
        MinecraftSetup.Draft draft = setup.newDraft();
        assertThrows(SettingException.class, () -> setup.toggle(draft, "leveling"));
        assertThrows(SettingException.class, () -> setup.toggle(draft, "nope"));
        assertThrows(SettingException.class, () -> setup.toggle(draft, null));
    }

    @Test
    void discordModulesAreNeverTouchedByAPreset() {
        MinecraftSetup.Draft draft = setup.newDraft();
        setup.choose(draft, "minimal");
        setup.apply(draft, "Alex");
        assertTrue(on("leveling"));
        assertTrue(on("automod"));
        assertNull(store.rows.get("leveling.enabled"));
    }

    @Test
    void aModuleThatCannotStartIsReportedAndSetupIsNotMarkedComplete() {
        fakes.get("economy").failEnable = true;
        MinecraftSetup.Draft first = setup.newDraft();
        setup.choose(first, "minimal");
        setup.apply(first, "Alex"); // economy off
        setup.clearState(); // an earlier completed run would leave its own marker; this run starts from "not done"
        fakes.get("economy").failEnable = true;
        MinecraftSetup.Draft draft = setup.newDraft();
        setup.choose(draft, "full");
        MinecraftSetup.Outcome out = setup.apply(draft, "Alex");
        assertFalse(out.completed());
        // Economy fails, and the twelve economy add-ons the full preset turns on cannot start without it.
        assertEquals(13, out.failed().size(), out.failed().toString());
        assertTrue(out.failed().stream().anyMatch(f -> f.startsWith("Economy:")), out.failed().toString());
        assertEquals(MC_MODULES - MODES - CONNECT - WORLDS - PRANKS - LOGIN - LOOKS - 15, out.changed().size(), "the other modules still switched");
        assertFalse(on("economy"), "the failed module keeps its old state");
        assertFalse(setup.status().completed());
    }

    @Test
    void failedMarkerWriteIsReportedButChangesStay() {
        state.failWrites = true;
        MinecraftSetup.Draft draft = setup.newDraft();
        setup.choose(draft, "minimal");
        MinecraftSetup.Outcome out = setup.apply(draft, "Alex");
        assertFalse(out.completed());
        assertEquals(ON_BY_DEFAULT - 3, out.changed().size());
        assertTrue(out.warning().contains("could not remember"));
        assertFalse(on("economy"));
        assertTrue(warnings.stream().anyMatch(w -> w.contains("/setup marker")));
    }

    @Test
    void unreadableStateReadsAsNotCompleted() {
        state.failReads = true;
        assertFalse(setup.status().completed());
        assertTrue(warnings.stream().anyMatch(w -> w.contains("Could not read")));
    }

    @Test
    void clearStateForgetsCompletionButKeepsSettings() {
        MinecraftSetup.Draft draft = setup.newDraft();
        setup.choose(draft, "minimal");
        setup.apply(draft, "Alex");
        assertTrue(setup.status().completed());
        setup.clearState();
        assertFalse(setup.status().completed());
        assertFalse(on("economy"));
    }

    @Test
    void keepPresetFinishesWithoutChanges() {
        MinecraftSetup.Outcome out = setup.apply(setup.newDraft(), "console");
        assertEquals(0, out.changed().size());
        assertEquals(MC_MODULES, out.unchanged());
        assertTrue(out.completed());
        assertEquals("keep", setup.status().preset());
    }

    @Test
    void anUnboundModuleIsLeftAloneAndDoesNotBlockCompletion() {
        ModuleRegistry registry = ModuleCatalog.defaults();
        SettingsService s = new SettingsService(registry, new SettingsAdminTest.MemStore(), config, warnings::add, () -> 1L);
        s.load();
        ModuleManager m = new ModuleManager(registry, s, warnings::add);
        m.bind("homes", new SettingsAdminTest.Fake()); // every other Minecraft module stays unbound
        m.start(ModuleSide.MINECRAFT);
        MinecraftSetup partial = new MinecraftSetup(new SettingsAdmin(s, m, warnings::add), new MemState(), () -> 1L, warnings::add);
        MinecraftSetup.Draft draft = partial.newDraft();
        partial.choose(draft, "minimal");
        MinecraftSetup.Outcome out = partial.apply(draft, "Alex");
        assertTrue(out.completed(), out.toString());
        assertEquals(List.of(), out.failed());
        assertThrows(SettingException.class, () -> partial.toggle(draft, "economy"));
        assertTrue(MinecraftSetup.lineText(partial.preview(draft).get(5)).contains("not available"));
    }

    @Test
    void lineTextShowsTheChange() {
        MinecraftSetup.Draft draft = setup.newDraft();
        setup.choose(draft, "minimal");
        setup.toggle(draft, "homes");
        List<String> text = setup.preview(draft).stream().map(MinecraftSetup::lineText).toList();
        assertTrue(text.contains("Homes: on -> off (changed by hand)"), text.toString());
        assertTrue(text.contains("Economy: on -> off"), text.toString());
        assertTrue(text.contains("Spawn: on (no change)"), text.toString());
    }

    @Test
    void lineFindsOneMinecraftModuleInAnyCaseAndNothingElse() {
        MinecraftSetup.Draft draft = setup.newDraft();
        MinecraftSetup.Line homes = setup.line(draft, "HoMeS");
        assertEquals("homes", homes.module().id());
        assertEquals(on("homes"), homes.current());
        assertNull(setup.line(draft, "leveling")); // a Discord module
        assertNull(setup.line(draft, "nope"));
        assertNull(setup.line(draft, null));
    }

    @Test
    void moduleIdListHasTheMinecraftModulesInOrder() {
        assertEquals(List.of("homes", "warps", "spawn", "tpa", "rtp", "economy", "trade", "kits", "stats", "moderation", "activity", "announcements", "protection",
                "adminutils", "social", "mail", "chat", "chatfilter", "visuals", "staff", "reports", "appeals", "claims", "blocklog",
                "rewards", "banknotes", "shop", "bounties", "bank", "auction", "jobs", "quests", "achievements", "seasons", "crates", "backpacks", "workstations", "panel", "combatlog",
                "worldrules", "hearts", "hardcore", "plots", "islands", "mines", "factions", "roleplay", "friends", "parties", "clans", "arenas", "gameevents", "bundles", "menus", "automation", "customcommands", "health", "backups", "security", "joinguard", "privacy",
                "vault", "placeholders", "luckperms", "bedrock", "worldedit", "regions", "api", "language", "datamove", "groups", "chestshops", "worlds", "hub", "twists", "manhunt", "oneblock", "sheep", "troll", "sounds", "login", "skins", "oldcombat", "mainrules", "unlocks"), setup.moduleIdList());
    }

    @Test
    void presetsLeaveConnectionsToOtherPluginsAloneUnlessTheyCouldNotRun() {
        assertTrue(manager.setEnabled("vault", true, "Alex").ok());
        assertTrue(manager.setEnabled("language", true, "Alex").ok());
        MinecraftSetup.Draft draft = setup.newDraft();
        setup.choose(draft, "full");
        assertEquals(List.of(), setup.apply(draft, "Alex").failed());
        assertTrue(on("vault") && on("language") && on("api"));
        assertFalse(on("luckperms"));
        setup.choose(draft, "minimal");
        assertEquals(List.of(), setup.apply(draft, "Alex").failed());
        assertFalse(on("vault"), "it needs the money, which this preset switches off");
        assertTrue(on("language") && on("api"));
    }

    @Test
    void applyTurnsOffADependentBeforeWhatItNeedsAndWarnsAboutAMissingNeed() {
        MinecraftSetup.Draft draft = setup.newDraft();
        setup.choose(draft, "minimal"); // moderation and appeals both go off: appeals must stop first
        MinecraftSetup.Outcome out = setup.apply(draft, "Alex");
        assertEquals(List.of(), out.failed());
        assertFalse(manager.isRunning("appeals"));
        assertFalse(manager.isRunning("moderation"));

        MinecraftSetup.Draft custom = setup.newDraft();
        setup.choose(custom, "minimal");
        setup.toggle(custom, "appeals"); // appeals on, moderation still off
        assertEquals(List.of("Appeals needs Moderation, which would be off."), setup.dependencyProblems(custom));
        MinecraftSetup.Outcome refused = setup.apply(custom, "Alex");
        assertEquals(1, refused.failed().size());
        assertTrue(refused.failed().get(0).contains("needs Moderation"), refused.failed().toString());
        assertFalse(on("appeals"), "a refused switch is not stored");
    }

    @Test
    void fullAndEssentialsKeepTheActivityLogAndMinimalDoesNot() {
        assertTrue(SetupPresets.find("full").modules().contains("activity"));
        assertTrue(SetupPresets.find("essentials").modules().contains("activity"));
        assertFalse(SetupPresets.find("minimal").modules().contains("activity"));
    }

    @Test
    void fullAndEssentialsKeepAnnouncementsAndMinimalDoesNot() {
        assertTrue(SetupPresets.find("full").modules().contains("announcements"));
        assertTrue(SetupPresets.find("essentials").modules().contains("announcements"));
        assertFalse(SetupPresets.find("minimal").modules().contains("announcements"));
    }

    @Test
    void fullAndEssentialsKeepSpawnProtectionAndMinimalDoesNot() {
        assertTrue(SetupPresets.find("full").modules().contains("protection"));
        assertTrue(SetupPresets.find("essentials").modules().contains("protection"));
        assertFalse(SetupPresets.find("minimal").modules().contains("protection"));
    }
}
