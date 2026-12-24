package com.mcserver.discordbot.settings;

import java.util.Set;
import java.util.HashSet;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The list of modules and settings that exist. Definitions only; values live in {@link SettingsService}.
 * Registering a module also defines its {@code <id>.enabled} switch, so every module has exactly one.
 * Registration order is kept: modules start in that order and stop in reverse.
 */
public final class ModuleRegistry {

    private final Map<String, ModuleDefinition> modules = new LinkedHashMap<>();
    private final Map<String, SettingDefinition> settings = new LinkedHashMap<>();
    private final Map<String, List<String>> requires = new LinkedHashMap<>();
    private final Map<String, List<String>> suggests = new LinkedHashMap<>();
    private final Map<String, List<String>> conflicts = new LinkedHashMap<>();

    public synchronized ModuleRegistry register(ModuleDefinition module) {
        if (modules.containsKey(module.id())) throw new IllegalStateException("Module already registered: " + module.id());
        SettingDefinition enabled = SettingDefinition.bool(module.enabledKey(), module.id(), module.defaultEnabled(),
                module.legacyEnabledPath(), "Turns " + module.displayName() + " on or off.");
        if (settings.containsKey(enabled.key())) throw new IllegalStateException("Setting already defined: " + enabled.key());
        modules.put(module.id(), module);
        settings.put(enabled.key(), enabled);
        return this;
    }

    public synchronized ModuleRegistry define(SettingDefinition setting) {
        if (!modules.containsKey(setting.moduleId())) {
            throw new IllegalStateException(setting.key() + ": module " + setting.moduleId() + " is not registered");
        }
        if (settings.containsKey(setting.key())) throw new IllegalStateException("Setting already defined: " + setting.key());
        settings.put(setting.key(), setting);
        return this;
    }

    /**
     * Declares that {@code moduleId} cannot run without each of {@code needed}. A needed module must already be
     * registered, so start order (registration order) always brings it up first and a cycle cannot be declared.
     *
     * @throws IllegalStateException unknown module, a module requiring itself, or a needed module registered later
     */
    public synchronized ModuleRegistry requires(String moduleId, String... needed) {
        checkRelation(moduleId, needed, true);
        List<String> list = requires.computeIfAbsent(moduleId, k -> new ArrayList<>());
        for (String n : needed) if (!list.contains(n)) list.add(n);
        return this;
    }

    /** Declares that {@code moduleId} works on its own but does more when each of {@code others} is on. */
    public synchronized ModuleRegistry suggests(String moduleId, String... others) {
        checkRelation(moduleId, others, false);
        List<String> list = suggests.computeIfAbsent(moduleId, k -> new ArrayList<>());
        for (String n : others) if (!list.contains(n)) list.add(n);
        return this;
    }

    /** Declares that the two modules cannot run at the same time (both would control the same thing). Works both ways. */
    public synchronized ModuleRegistry conflicts(String a, String b) {
        checkRelation(a, new String[] {b}, false);
        for (String[] pair : new String[][] {{a, b}, {b, a}}) {
            List<String> list = conflicts.computeIfAbsent(pair[0], k -> new ArrayList<>());
            if (!list.contains(pair[1])) list.add(pair[1]);
        }
        if (requirements(a).contains(b) || requirements(b).contains(a)) throw new IllegalStateException(a + " needs and conflicts with " + b);
        return this;
    }

    private final Set<Set<String>> apartByWorlds = new HashSet<>();

    /** A conflict of two modules that does not count with several worlds, because no world has both of them on. */
    public synchronized ModuleRegistry apartByWorlds(String a, String b) {
        apartByWorlds.add(Set.of(a, b));
        return conflicts(a, b);
    }

    /** Whether the two exclude each other on the whole server. {@code several}: the worlds module is on. */
    public synchronized boolean clash(String a, String b, boolean several) {
        return conflicts(a).contains(b) && !(several && apartByWorlds.contains(Set.of(a, b)));
    }

    /** Modules that cannot run together with this one. */
    public synchronized List<String> conflicts(String moduleId) {
        return List.copyOf(conflicts.getOrDefault(moduleId, List.of()));
    }

    private void checkRelation(String moduleId, String[] others, boolean ordered) {
        if (!modules.containsKey(moduleId)) throw new IllegalStateException("Module not registered: " + moduleId);
        List<String> order = new ArrayList<>(modules.keySet());
        for (String other : others) {
            if (!modules.containsKey(other)) throw new IllegalStateException(moduleId + ": unknown module " + other);
            if (other.equals(moduleId)) throw new IllegalStateException(moduleId + " cannot depend on itself");
            if (ordered && order.indexOf(other) > order.indexOf(moduleId)) {
                throw new IllegalStateException(moduleId + " requires " + other + ", which must be registered first");
            }
        }
    }

    /** Modules this one cannot run without, in declaration order. */
    public synchronized List<String> requirements(String moduleId) {
        return List.copyOf(requires.getOrDefault(moduleId, List.of()));
    }

    /** Modules this one works better with. */
    public synchronized List<String> suggestions(String moduleId) {
        return List.copyOf(suggests.getOrDefault(moduleId, List.of()));
    }

    /** Modules that require {@code moduleId}, in registration order. */
    public synchronized List<String> dependents(String moduleId) {
        List<String> out = new ArrayList<>();
        for (Map.Entry<String, List<String>> e : requires.entrySet()) if (e.getValue().contains(moduleId)) out.add(e.getKey());
        return out;
    }

    public synchronized ModuleDefinition module(String id) {
        return modules.get(id);
    }

    public synchronized SettingDefinition setting(String key) {
        return settings.get(key);
    }

    public synchronized List<ModuleDefinition> modules() {
        return List.copyOf(modules.values());
    }

    public synchronized Collection<SettingDefinition> settings() {
        return Collections.unmodifiableList(new ArrayList<>(settings.values()));
    }

    /** All settings of one module, its {@code enabled} switch first. */
    public synchronized List<SettingDefinition> settingsOf(String moduleId) {
        List<SettingDefinition> out = new ArrayList<>();
        for (SettingDefinition s : settings.values()) if (s.moduleId().equals(moduleId)) out.add(s);
        return out;
    }
}
