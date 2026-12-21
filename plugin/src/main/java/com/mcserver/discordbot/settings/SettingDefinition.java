package com.mcserver.discordbot.settings;

import java.util.regex.Pattern;

/**
 * One setting in the shared model. Every setting belongs to a module.
 *
 * @param min        INT: lowest allowed value. Ignored for BOOLEAN.
 * @param max        INT: highest allowed value. STRING: longest allowed length.
 * @param legacyPath config.yml path read as a fallback when nothing is stored; null if none
 */
public record SettingDefinition(String key, String moduleId, SettingType type, String defaultValue,
                                long min, long max, String legacyPath, String description) {

    private static final Pattern KEY = Pattern.compile("[a-z][a-z0-9_.-]{0,63}");

    public SettingDefinition {
        if (key == null || !KEY.matcher(key).matches()) throw new IllegalArgumentException("Bad setting key: " + key);
        if (moduleId == null || type == null || description == null || description.isBlank()) {
            throw new IllegalArgumentException(key + ": module, type and description are required");
        }
        if (type == SettingType.INT && min > max) throw new IllegalArgumentException(key + ": min > max");
        // The default must itself be valid, so "reset" can never produce an invalid value.
        try {
            defaultValue = type.normalise(key, defaultValue, min, max);
        } catch (SettingException e) {
            throw new IllegalArgumentException("Invalid default - " + e.getMessage(), e);
        }
    }

    public static SettingDefinition bool(String key, String moduleId, boolean def, String legacyPath, String description) {
        return new SettingDefinition(key, moduleId, SettingType.BOOLEAN, Boolean.toString(def), 0, 0, legacyPath, description);
    }

    public static SettingDefinition integer(String key, String moduleId, long def, long min, long max, String legacyPath, String description) {
        return new SettingDefinition(key, moduleId, SettingType.INT, Long.toString(def), min, max, legacyPath, description);
    }

    public static SettingDefinition string(String key, String moduleId, String def, int maxLength, String legacyPath, String description) {
        return new SettingDefinition(key, moduleId, SettingType.STRING, def, 0, maxLength, legacyPath, description);
    }
}
