package com.mcserver.discordbot.settings;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

/**
 * The logic of the Minecraft {@code /setup} wizard, without any Minecraft types (the GUI and the command are thin
 * layers over it, like {@link SettingsAdmin}). The wizard works on a {@link Draft}: a chosen {@link SetupPresets
 * preset} plus single-module tweaks. Nothing changes until {@link #apply}, which switches modules through
 * {@link SettingsAdmin#set}, so a module really starts or stops and a module that cannot start is reported.
 *
 * <p>Scope: only modules whose side is {@link ModuleSide#MINECRAFT}. Discord modules and Discord's own
 * {@code /setup} are not touched. Switching a module off never deletes its data. Nothing is rolled back when one
 * switch fails: each module is independent and the outcome lists exactly what changed and what did not.
 */
public final class MinecraftSetup {

    /** Stored in {@code setup_state}: {@code "true"} once an apply finished without a failed switch. */
    public static final String KEY_COMPLETED = "minecraft.completed";
    /** Stored in {@code setup_state}: the preset id the last completed apply used, or {@link #CUSTOM}. */
    public static final String KEY_PRESET = "minecraft.preset";
    public static final String CUSTOM = "custom";

    /** The wizard's choices so far. Mutated only through {@link MinecraftSetup#choose} and {@link MinecraftSetup#toggle}. */
    public static final class Draft {
        private String presetId = SetupPresets.KEEP_ID;
        private final Map<String, Boolean> tweaks = new LinkedHashMap<>();

        public String presetId() {
            return presetId;
        }

        /** Modules whose target differs from what the preset says (module id to wanted state). */
        public Map<String, Boolean> tweaks() {
            return Collections.unmodifiableMap(tweaks);
        }
    }

    /**
     * One module in the review: {@code current} is what it is now, {@code target} what applying would make it;
     * {@code tweaked} means the target was changed by hand after choosing the preset.
     */
    public record Line(ModuleDefinition module, SettingsAdmin.Status status, boolean current, boolean target, boolean tweaked) {
        public boolean changes() {
            return current != target;
        }
    }

    public record Status(boolean completed, String preset, String by, long at) { }

    /**
     * @param changed   one text per switch that was made
     * @param failed    one text per switch that could not be made (the module keeps its old state)
     * @param unchanged how many modules were already as wanted
     * @param completed true when nothing failed and the marker was saved
     * @param warning   null, or a note when the marker could not be saved
     */
    public record Outcome(List<String> changed, List<String> failed, int unchanged, boolean completed, String warning) { }

    private final SettingsAdmin admin;
    private final SetupStateStore store;
    private final LongSupplier clock;
    private final Consumer<String> warn;

    public MinecraftSetup(SettingsAdmin admin, SetupStateStore store, LongSupplier clock, Consumer<String> warn) {
        this.admin = admin;
        this.store = store;
        this.clock = clock;
        this.warn = warn;
    }

    /** Problems in the built-in presets for this registry (unknown module, not a Minecraft module). Empty when fine. */
    public static List<String> validatePresets(ModuleRegistry registry) {
        List<String> problems = new ArrayList<>();
        for (SetupPresets.Preset preset : SetupPresets.all()) {
            if (preset.keepsCurrent()) continue;
            for (String id : preset.modules()) {
                ModuleDefinition module = registry.module(id);
                if (module != null) {
                    for (String need : registry.requirements(id)) {
                        if (!preset.modules().contains(need)) problems.add("Preset " + preset.id() + " turns on " + id + " without " + need);
                    }
                    for (String other : registry.conflicts(id)) {
                        if (preset.modules().contains(other)) problems.add("Preset " + preset.id() + " turns on both " + id + " and " + other);
                    }
                }
                if (module == null) problems.add("Preset " + preset.id() + " names unknown module " + id);
                else if (module.side() != ModuleSide.MINECRAFT) problems.add("Preset " + preset.id() + " names non-Minecraft module " + id);
            }
        }
        return problems;
    }

    // ---- the draft -----------------------------------------------------------------------------------

    public Draft newDraft() {
        return new Draft();
    }

    public List<SetupPresets.Preset> presets() {
        return SetupPresets.all();
    }

    /** Picks a preset and drops any single-module tweaks made before. */
    public void choose(Draft draft, String presetId) {
        SetupPresets.Preset preset = SetupPresets.find(presetId);
        if (preset == null) {
            throw new SettingException("Unknown preset: " + presetId + ". Presets: " + presetIds() + ".");
        }
        draft.presetId = preset.id();
        draft.tweaks.clear();
    }

    /** Flips the target of one Minecraft module. Flipping it back to what the preset says removes the tweak. */
    public void toggle(Draft draft, String moduleId) {
        String id = moduleId == null ? "" : moduleId.toLowerCase(Locale.ROOT);
        Line line = line(draft, id);
        if (line == null) throw new SettingException("Unknown module for /setup: " + moduleId + ". Modules: " + moduleIds() + ".");
        if (line.status() == SettingsAdmin.Status.UNAVAILABLE) {
            throw new SettingException(line.module().displayName() + " is not available in this build, so setup cannot change it.");
        }
        boolean wanted = !line.target();
        if (wanted == presetTarget(SetupPresets.find(draft.presetId), id, line.current(), admin.registry().requirements(id))) draft.tweaks.remove(id);
        else draft.tweaks.put(id, wanted);
    }

    /** The review line of one Minecraft module (any case), or null when there is no such module. */
    public Line line(Draft draft, String moduleId) {
        String id = moduleId == null ? "" : moduleId.toLowerCase(Locale.ROOT);
        for (Line l : preview(draft)) if (l.module().id().equals(id)) return l;
        return null;
    }

    /** The ids of the Minecraft modules {@code /setup} handles, in registry order. */
    public List<String> moduleIdList() {
        List<String> ids = new ArrayList<>();
        for (SettingsAdmin.ModuleRow row : admin.modules()) if (row.module().side() == ModuleSide.MINECRAFT) ids.add(row.module().id());
        return ids;
    }

    /** Every Minecraft module with its current and wanted state, in registry order. */
    /**
     * Plain-text warnings for a draft: a module that would be on while a module it needs would be off. Applying
     * anyway leaves that module off and reports why.
     */
    public List<String> dependencyProblems(Draft draft) {
        List<Line> lines = preview(draft);
        java.util.Map<String, Boolean> target = new java.util.HashMap<>();
        for (Line l : lines) target.put(l.module().id(), l.target());
        ModuleRegistry registry = admin.registry();
        List<String> out = new ArrayList<>();
        for (Line l : lines) {
            if (!l.target()) continue;
            for (String need : registry.requirements(l.module().id())) {
                if (Boolean.FALSE.equals(target.get(need))) {
                    out.add(l.module().displayName() + " needs " + registry.module(need).displayName() + ", which would be off.");
                }
            }
            for (String other : registry.conflicts(l.module().id())) {
                if (Boolean.TRUE.equals(target.get(other)) && l.module().id().compareTo(other) < 0) {
                    out.add(l.module().displayName() + " cannot run together with " + registry.module(other).displayName() + "; only one of them would start.");
                }
            }
        }
        return out;
    }

    public List<Line> preview(Draft draft) {
        SetupPresets.Preset preset = SetupPresets.find(draft.presetId);
        List<Line> lines = new ArrayList<>();
        for (SettingsAdmin.ModuleRow row : admin.modules()) {
            ModuleDefinition module = row.module();
            if (module.side() != ModuleSide.MINECRAFT) continue;
            if (row.status() == SettingsAdmin.Status.UNAVAILABLE) { // nothing can switch it, so setup leaves it alone
                lines.add(new Line(module, row.status(), row.enabled(), row.enabled(), false));
                continue;
            }
            boolean base = presetTarget(preset, module.id(), row.enabled(), admin.registry().requirements(module.id()));
            Boolean tweak = draft.tweaks.get(module.id());
            lines.add(new Line(module, row.status(), row.enabled(), tweak != null ? tweak : base, tweak != null));
        }
        return lines;
    }

    private static boolean presetTarget(SetupPresets.Preset preset, String moduleId, boolean current, List<String> needs) {
        if (preset == null || preset.keepsCurrent()) return current;
        if (moduleId.equals("login") || moduleId.equals("skins")) return current; // who may come in and how they look is no question of a preset
        if (ConnectModules.IDS.contains(moduleId)) return current && preset.modules().containsAll(needs);
        return preset.modules().contains(moduleId);
    }

    // ---- applying ------------------------------------------------------------------------------------

    /**
     * Switches every module whose target differs from its current state, then saves the completed marker if
     * nothing failed. Safe to call twice: the second call finds nothing to change.
     */
    public Outcome apply(Draft draft, String actor) {
        List<String> changed = new ArrayList<>();
        List<String> failed = new ArrayList<>();
        int unchanged = 0;
        // Switch-offs first, dependents before what they need; then switch-ons, needed modules first.
        List<Line> lines = preview(draft);
        List<Line> order = new ArrayList<>();
        for (int i = lines.size() - 1; i >= 0; i--) if (lines.get(i).changes() && !lines.get(i).target()) order.add(lines.get(i));
        for (Line line : lines) if (line.changes() && line.target()) order.add(line);
        for (Line line : lines) if (!line.changes()) unchanged++;
        for (Line line : order) {
            String name = line.module().displayName();
            ModuleManager.Result result = admin.set(line.module().enabledKey(), Boolean.toString(line.target()), actor);
            if (result.ok()) changed.add(name + " is now " + (line.target() ? "on" : "off") + ".");
            else failed.add(name + ": " + result.message());
        }
        boolean completed = false;
        String warning = null;
        if (failed.isEmpty()) {
            try {
                long now = clock.getAsLong();
                store.put(KEY_COMPLETED, "true", actor, now);
                store.put(KEY_PRESET, draft.tweaks.isEmpty() ? draft.presetId : CUSTOM, actor, now);
                completed = true;
            } catch (RuntimeException e) {
                warn.accept("Could not save the /setup marker: " + e);
                warning = "The changes were made, but Cubora could not remember that setup is done (see the server log).";
            }
        }
        return new Outcome(changed, failed, unchanged, completed, warning);
    }

    // ---- state ---------------------------------------------------------------------------------------

    /** Whether a wizard run has finished, by whom and when. Not completed if the state cannot be read. */
    public Status status() {
        try {
            Map<String, SetupStateStore.Entry> all = store.loadAll();
            SetupStateStore.Entry done = all.get(KEY_COMPLETED);
            if (done == null || !Boolean.parseBoolean(done.value())) return new Status(false, null, null, 0);
            SetupStateStore.Entry preset = all.get(KEY_PRESET);
            return new Status(true, preset == null ? CUSTOM : preset.value(), done.updatedBy(), done.updatedAt());
        } catch (RuntimeException e) {
            warn.accept("Could not read the /setup marker: " + e);
            return new Status(false, null, null, 0);
        }
    }

    /** Forgets that setup was completed so the wizard reads as not done. Module settings are left as they are. */
    public void clearState() {
        try {
            store.delete(KEY_COMPLETED);
            store.delete(KEY_PRESET);
        } catch (RuntimeException e) {
            warn.accept("Could not clear the /setup marker: " + e);
            throw new SettingException("Could not clear the setup marker (see the server log).");
        }
    }

    // ---- text ----------------------------------------------------------------------------------------

    public static String lineText(Line line) {
        String now = line.current() ? "on" : "off";
        String name = line.module().displayName();
        if (line.status() == SettingsAdmin.Status.UNAVAILABLE) return name + ": " + now + " (not available in this build)";
        if (!line.changes()) return name + ": " + now + " (no change)";
        return name + ": " + now + " -> " + (line.target() ? "on" : "off") + (line.tweaked() ? " (changed by hand)" : "");
    }

    private String presetIds() {
        return String.join(", ", SetupPresets.all().stream().map(SetupPresets.Preset::id).toList());
    }

    private String moduleIds() {
        return String.join(", ", moduleIdList());
    }
}
