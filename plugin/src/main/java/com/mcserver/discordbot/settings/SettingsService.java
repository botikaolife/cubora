package com.mcserver.discordbot.settings;

import com.mcserver.discordbot.config.ConfigSource;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

/**
 * The one read/write path for settings, used by both the Minecraft and the Discord side.
 *
 * <p>A value is resolved in this order: a stored override (set through {@link #set}), then the legacy
 * config.yml path of the definition (so servers upgrading keep their choices), then the built-in default.
 * config.yml is never modified. Reads are served from memory; writes go to SQLite first and the memory
 * copy second, so a failed write changes nothing. Changes apply on the next read, no restart needed.
 * Writes are rare (a person changing a setting), so they run on the caller's thread.
 */
public final class SettingsService {

    public enum Source { STORED, CONFIG_FILE, DEFAULT }

    /** The effective value of a setting and where it came from. */
    public record Resolved(String value, Source source) { }

    private final ModuleRegistry registry;
    private final ModuleSettingsStore store;
    private final ConfigSource legacy;
    private final Consumer<String> warn;
    private final LongSupplier clock;
    private final Map<String, String> overrides = new ConcurrentHashMap<>();
    private final Set<String> warned = new HashSet<>();

    public SettingsService(ModuleRegistry registry, ModuleSettingsStore store, ConfigSource legacy,
                           Consumer<String> warn, LongSupplier epochSeconds) {
        this.registry = registry;
        this.store = store;
        this.legacy = legacy;
        this.warn = warn;
        this.clock = epochSeconds;
    }

    /** Reads stored overrides into memory. Stored values that are no longer valid are ignored with a warning, not deleted. */
    public synchronized void load() {
        overrides.clear();
        for (Map.Entry<String, String> e : store.loadAll().entrySet()) {
            SettingDefinition def = registry.setting(e.getKey());
            if (def == null) continue; // belongs to a module this build doesn't have; keep the row, ignore it
            try {
                overrides.put(e.getKey(), def.type().normalise(def.key(), e.getValue(), def.min(), def.max()));
            } catch (SettingException ex) {
                warnOnce("stored:" + e.getKey(), "Ignoring stored setting " + ex.getMessage());
            }
        }
    }

    /** The definitions this service resolves against (read-only use: UIs list modules and settings from it). */
    public ModuleRegistry registry() {
        return registry;
    }

    public Resolved resolve(String key) {
        SettingDefinition def = require(key);
        String stored = overrides.get(key);
        if (stored != null) return new Resolved(stored, Source.STORED);
        return resolveUnstored(key, def);
    }

    /** The value a setting would have without its in-game override (config.yml, or the default). */
    public String withoutOverride(String key) {
        return resolveUnstored(key, require(key)).value();
    }

    private Resolved resolveUnstored(String key, SettingDefinition def) {
        if (def.legacyPath() != null) {
            String raw = legacy.getString(def.legacyPath(), null);
            if (raw != null) {
                try {
                    return new Resolved(def.type().normalise(key, raw, def.min(), def.max()), Source.CONFIG_FILE);
                } catch (SettingException ex) {
                    warnOnce("legacy:" + key, "config.yml " + def.legacyPath() + " is invalid (" + ex.getMessage()
                            + ") - using the default " + def.defaultValue() + ".");
                }
            }
        }
        return new Resolved(def.defaultValue(), Source.DEFAULT);
    }

    public String get(String key) {
        return resolve(key).value();
    }

    public boolean getBoolean(String key) {
        expect(key, SettingType.BOOLEAN);
        return Boolean.parseBoolean(get(key));
    }

    public long getInt(String key) {
        expect(key, SettingType.INT);
        return Long.parseLong(get(key));
    }

    public boolean isModuleEnabled(String moduleId) {
        if (registry.module(moduleId) == null) throw new SettingException("Unknown module: " + moduleId);
        return getBoolean(moduleId + ".enabled");
    }

    /**
     * Validates and stores a value.
     *
     * @return the normalised value now in effect
     * @throws SettingException unknown key or invalid value; nothing is changed
     */
    public synchronized String set(String key, String raw, String actor) {
        SettingDefinition def = require(key);
        String value = def.type().normalise(key, raw, def.min(), def.max());
        store.put(key, value, actor == null ? "" : actor, clock.getAsLong());
        overrides.put(key, value);
        return value;
    }

    /** Removes the stored override so the config.yml value (or the default) applies again. */
    public synchronized void reset(String key) {
        require(key);
        store.delete(key);
        overrides.remove(key);
    }

    /** The stored override, or null when the setting is not overridden. */
    public String stored(String key) {
        require(key);
        return overrides.get(key);
    }

    /** Puts a setting back to what {@link #stored} returned earlier (null = no override). */
    synchronized void restore(String key, String previousStored, String actor) {
        if (previousStored == null) reset(key);
        else set(key, previousStored, actor);
    }

    private SettingDefinition require(String key) {
        SettingDefinition def = registry.setting(key);
        if (def == null) throw new SettingException("Unknown setting: " + key);
        return def;
    }

    private void expect(String key, SettingType type) {
        if (require(key).type() != type) throw new SettingException(key + " is not a " + type.name().toLowerCase() + " setting.");
    }

    private void warnOnce(String id, String message) {
        boolean first;
        synchronized (warned) {
            first = warned.add(id);
        }
        if (first) warn.accept(message);
    }
}
