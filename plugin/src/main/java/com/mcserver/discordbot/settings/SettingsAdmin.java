package com.mcserver.discordbot.settings;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Everything a settings screen or command does, without any Minecraft or Discord types, so it is unit tested
 * without a server. The {@code /settings} GUI and command are thin layers over this class.
 *
 * <p>Module switches ({@code <id>.enabled}) always go through {@link ModuleManager}, so switching a module really
 * starts or stops it; every other value goes through {@link SettingsService}. All messages are plain text that is
 * safe to show to the person who asked; callers add colour.
 */
public final class SettingsAdmin {

    /** What a module is doing, for display. */
    public enum Status { ON, OFF, FAILED, PENDING, UNAVAILABLE }

    public record ModuleRow(ModuleDefinition module, boolean enabled, Status status,
                            SettingsService.Source source, int extraSettings) { }

    public record SettingRow(SettingDefinition def, String value, SettingsService.Source source) { }

    private final SettingsService settings;
    private final ModuleManager modules;
    private final ModuleRegistry registry;
    private final Consumer<String> warn;
    private volatile java.util.function.Function<String, List<String>> commandsOf = id -> List.of();

    /** Lets the overview name each module's commands (set by the Minecraft side, which owns them). */
    public void commandLookup(java.util.function.Function<String, List<String>> lookup) {
        this.commandsOf = lookup == null ? id -> List.of() : lookup;
    }

    public ModuleRegistry registry() {
        return registry;
    }

    public SettingsAdmin(SettingsService settings, ModuleManager modules, Consumer<String> warn) {
        this.settings = settings;
        this.modules = modules;
        this.registry = settings.registry();
        this.warn = warn;
    }

    // ---- reading -------------------------------------------------------------------------------------

    public List<ModuleRow> modules() {
        List<ModuleRow> rows = new ArrayList<>();
        for (ModuleDefinition module : registry.modules()) rows.add(row(module));
        return rows;
    }

    /** One module's row, or null for an unknown id. */
    public ModuleRow row(String moduleId) {
        ModuleDefinition module = registry.module(moduleId);
        return module == null ? null : row(module);
    }

    private ModuleRow row(ModuleDefinition module) {
        boolean enabled = settings.isModuleEnabled(module.id());
        Status status;
        if (!modules.isBound(module.id())) status = Status.UNAVAILABLE;
        else if (!enabled) status = Status.OFF;
        else {
            ModuleManager.State state = modules.state(module.id());
            status = state == ModuleManager.State.RUNNING ? Status.ON
                    : state == ModuleManager.State.FAILED ? Status.FAILED : Status.PENDING;
        }
        return new ModuleRow(module, enabled, status, settings.resolve(module.enabledKey()).source(),
                registry.settingsOf(module.id()).size() - 1);
    }

    /** The settings of a module other than its on/off switch, with their current values. Empty for an unknown module. */
    public List<SettingRow> settingsOf(String moduleId) {
        List<SettingRow> rows = new ArrayList<>();
        ModuleDefinition module = registry.module(moduleId);
        if (module == null) return rows;
        for (SettingDefinition def : registry.settingsOf(moduleId)) {
            if (def.key().equals(module.enabledKey())) continue;
            SettingsService.Resolved r = settings.resolve(def.key());
            rows.add(new SettingRow(def, r.value(), r.source()));
        }
        return rows;
    }

    public ModuleDefinition module(String moduleId) {
        return registry.module(moduleId);
    }

    public List<String> moduleIds() {
        return registry.modules().stream().map(ModuleDefinition::id).toList();
    }

    public List<String> settingKeys() {
        return registry.settings().stream().map(SettingDefinition::key).toList();
    }

    public SettingDefinition definition(String key) {
        return registry.setting(key);
    }

    /**
     * Plain-text lines for chat or the console: every module, or just {@code moduleId}.
     *
     * @throws SettingException unknown module id
     */
    public List<String> describe(String moduleId) {
        List<ModuleRow> rows = new ArrayList<>();
        if (moduleId == null) {
            rows.addAll(modules());
        } else {
            ModuleRow one = row(moduleId.toLowerCase(java.util.Locale.ROOT));
            if (one == null) throw new SettingException("Unknown module: " + moduleId + ". Modules: " + String.join(", ", moduleIds()) + ".");
            rows.add(one);
        }
        List<String> lines = new ArrayList<>();
        for (ModuleRow row : rows) {
            lines.add(row.module().displayName() + " (" + row.module().id() + "): " + statusText(row.status())
                    + " [" + sourceLabel(row.source()) + "] - " + row.module().description());
            lines.addAll(relations(row.module().id(), row.status()));
            for (SettingRow s : settingsOf(row.module().id())) {
                lines.add("  " + s.def().key() + " = " + displayValue(s.def(), s.value()) + " [" + sourceLabel(s.source())
                        + "; default " + displayValue(s.def(), s.def().defaultValue()) + "; " + rangeText(s.def()) + "] - "
                        + s.def().description());
            }
        }
        return lines;
    }

    /**
     * Extra overview lines for one module: why it is not running, what it needs, what it works better with and its
     * commands. Empty lines are left out.
     */
    public List<String> relations(String moduleId, Status status) {
        List<String> lines = new ArrayList<>();
        if (status == Status.FAILED || status == Status.PENDING) {
            String reason = modules.reason(moduleId);
            if (reason != null) lines.add("  Not running: " + reason + ".");
        }
        List<String> needs = registry.requirements(moduleId);
        if (!needs.isEmpty()) lines.add("  Needs: " + names(needs) + ".");
        List<String> better = registry.suggestions(moduleId);
        if (!better.isEmpty()) lines.add("  Works better with: " + names(better) + ".");
        List<String> dependents = registry.dependents(moduleId);
        if (!dependents.isEmpty()) lines.add("  Needed by: " + names(dependents) + ".");
        List<String> clashes = registry.conflicts(moduleId);
        if (!clashes.isEmpty()) lines.add("  Cannot run together with: " + names(clashes) + ".");
        List<String> commands = commandsOf.apply(moduleId);
        if (commands != null && !commands.isEmpty()) {
            lines.add("  Commands: /" + String.join(", /", commands) + ".");
        }
        return lines;
    }

    private String names(List<String> ids) {
        List<String> out = new ArrayList<>();
        for (String id : ids) {
            ModuleDefinition m = registry.module(id);
            out.add(m == null ? id : m.displayName() + " (" + id + ")");
        }
        return String.join(", ", out);
    }

    // ---- changing ------------------------------------------------------------------------------------

    /** Validates and applies a value. A module's {@code .enabled} key starts or stops the module. */
    public ModuleManager.Result set(String key, String raw, String actor) {
        try {
            SettingDefinition def = registry.setting(key);
            if (def == null) return fail("Unknown setting: " + key + ". Use /settings list.");
            ModuleDefinition owner = switchOwner(key);
            if (owner != null) {
                String value = def.type().normalise(key, raw, def.min(), def.max());
                return modules.setEnabled(owner.id(), Boolean.parseBoolean(value), actor);
            }
            String now = settings.set(key, raw, actor);
            return new ModuleManager.Result(true, key + " is now " + displayValue(def, now) + ".");
        } catch (SettingException e) {
            return fail(e.getMessage());
        } catch (RuntimeException e) {
            warn.accept("Could not save setting " + key + ": " + e);
            return fail("Could not save " + key + " (see the server log). Nothing was changed.");
        }
    }

    /**
     * Removes the in-game value so the config.yml value (or the default) applies again. For a module switch the
     * module is started or stopped to match; if it cannot start the in-game value is put back.
     */
    public ModuleManager.Result reset(String key, String actor) {
        try {
            SettingDefinition def = registry.setting(key);
            if (def == null) return fail("Unknown setting: " + key + ". Use /settings list.");
            String previous = settings.stored(key);
            if (previous == null) {
                return new ModuleManager.Result(true, key + " has no in-game value; it is " + displayValue(def, settings.get(key)) + " (" + sourceLabel(settings.resolve(key).source()) + ").");
            }
            settings.reset(key);
            ModuleDefinition owner = switchOwner(key);
            if (owner != null && modules.isBound(owner.id())) {
                modules.reconcile();
                if (settings.getBoolean(key) && modules.state(owner.id()) == ModuleManager.State.FAILED) {
                    settings.restore(key, previous, actor);
                    return fail(owner.displayName() + " could not start (see the server log). The setting was not changed.");
                }
            }
            return new ModuleManager.Result(true, key + " is back to " + displayValue(def, settings.get(key)) + " (" + sourceLabel(settings.resolve(key).source()) + ").");
        } catch (SettingException e) {
            return fail(e.getMessage());
        } catch (RuntimeException e) {
            warn.accept("Could not reset setting " + key + ": " + e);
            return fail("Could not reset " + key + " (see the server log). Nothing was changed.");
        }
    }

    /**
     * What a click does: on/off values (and module switches) flip; numbers move one {@link #unit} up
     * ({@code direction > 0}) or down, ten units when {@code large}; text cannot be clicked.
     */
    public ModuleManager.Result adjust(String key, int direction, boolean large, String actor) {
        SettingDefinition def = registry.setting(key);
        if (def == null) return fail("Unknown setting: " + key + ". Use /settings list.");
        try {
            switch (def.type()) {
                case BOOLEAN:
                    return set(key, Boolean.toString(!settings.getBoolean(key)), actor);
                case INT: {
                    long current = settings.getInt(key);
                    long next = step(def, current, direction, large);
                    if (next == current) {
                        return new ModuleManager.Result(false, key + " is already at its " + (direction < 0 ? "lowest" : "highest") + " value (" + current + ").");
                    }
                    return set(key, Long.toString(next), actor);
                }
                default:
                    return fail(key + " is text. Change it with /settings set " + key + " <text>.");
            }
        } catch (SettingException e) {
            return fail(e.getMessage());
        }
    }

    // ---- pure helpers --------------------------------------------------------------------------------

    /** Size of one click for a number: 1 for small ranges, growing by tens (0-86400 moves by 100). */
    public static long unit(SettingDefinition def) {
        long range = Math.max(1, def.max() - def.min());
        long unit = 1;
        while (range >= unit * 1000) unit *= 10;
        return unit;
    }

    /** The next value after a click, kept inside the definition's limits. */
    public static long step(SettingDefinition def, long current, int direction, boolean large) {
        long delta = unit(def) * (large ? 10 : 1) * Integer.signum(direction);
        return Math.max(def.min(), Math.min(def.max(), current + delta));
    }

    public static String displayValue(SettingDefinition def, String value) {
        if (def.type() == SettingType.BOOLEAN) return Boolean.parseBoolean(value) ? "on" : "off";
        return def.type() == SettingType.STRING && value.isEmpty() ? "(empty)" : value;
    }

    public static String rangeText(SettingDefinition def) {
        return switch (def.type()) {
            case BOOLEAN -> "on or off";
            case INT -> def.min() + " to " + def.max();
            case STRING -> "up to " + def.max() + " characters";
        };
    }

    public static String sourceLabel(SettingsService.Source source) {
        return switch (source) {
            case STORED -> "set in-game";
            case CONFIG_FILE -> "from config.yml";
            case DEFAULT -> "default";
        };
    }

    public static String statusText(Status status) {
        return switch (status) {
            case ON -> "on";
            case OFF -> "off";
            case FAILED -> "failed to start";
            case PENDING -> "waiting to start";
            case UNAVAILABLE -> "not available right now";
        };
    }

    private ModuleDefinition switchOwner(String key) {
        for (ModuleDefinition module : registry.modules()) {
            if (module.enabledKey().equals(key)) return module;
        }
        return null;
    }

    private static ModuleManager.Result fail(String message) {
        return new ModuleManager.Result(false, message);
    }
}
