package com.mcserver.discordbot.settings;

import java.util.regex.Pattern;

/**
 * A switchable feature. Its on/off state is the setting {@link #enabledKey()}.
 *
 * @param legacyEnabledPath the config.yml path that used to hold the switch (read as a fallback so existing
 *                          servers keep their choice); null for modules that never had one
 */
public record ModuleDefinition(String id, String displayName, String description, ModuleSide side,
                               boolean defaultEnabled, String legacyEnabledPath) {

    private static final Pattern ID = Pattern.compile("[a-z][a-z0-9_-]{0,31}");
    /** Discord slash descriptions are capped at 100 characters; module text is reused there, so cap it here. */
    public static final int MAX_DESCRIPTION = 100;

    public ModuleDefinition {
        if (id == null || !ID.matcher(id).matches()) throw new IllegalArgumentException("Bad module id: " + id);
        if (displayName == null || displayName.isBlank()) throw new IllegalArgumentException(id + ": display name required");
        if (description == null || description.isBlank() || description.length() > MAX_DESCRIPTION) {
            throw new IllegalArgumentException(id + ": description must be 1-" + MAX_DESCRIPTION + " characters");
        }
        if (side == null) throw new IllegalArgumentException(id + ": side required");
    }

    public String enabledKey() {
        return id + ".enabled";
    }
}
