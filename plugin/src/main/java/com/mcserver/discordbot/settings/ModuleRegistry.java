package com.mcserver.discordbot.settings;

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
