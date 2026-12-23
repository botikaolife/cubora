package com.mcserver.discordbot.settings;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * A server profile: a named set of setting values. Module switches are ordinary values ({@code homes.enabled = true}).
 * Anything a profile does not name is left alone when it is applied. Profiles only hold settings: never permissions,
 * player data or worlds.
 *
 * @param basedOn id of the profile this one was cloned from, or an empty text
 * @param values  setting key to normalised value
 */
public record ServerProfile(String id, String name, String description, String basedOn, Map<String, String> values) {

    private static final Pattern ID = Pattern.compile("[a-z0-9][a-z0-9_-]{0,31}");
    public static final int MAX_NAME = 48;
    public static final int MAX_DESCRIPTION = 300;

    public ServerProfile {
        if (!validId(id)) throw new SettingException("A profile id is 1 to 32 of: a-z, 0-9, _ and -.");
        name = text(name == null || name.isBlank() ? id : name, MAX_NAME);
        description = text(description == null ? "" : description, MAX_DESCRIPTION);
        basedOn = basedOn == null || !validId(basedOn) ? "" : basedOn;
        values = Collections.unmodifiableMap(new LinkedHashMap<>(values));
    }

    public static boolean validId(String id) {
        return id != null && ID.matcher(id).matches();
    }

    private static String text(String raw, int max) {
        String clean = raw.replaceAll("[\\p{Cntrl}\u00a7]", " ").strip();
        return clean.length() > max ? clean.substring(0, max) : clean;
    }

    public ServerProfile withValues(Map<String, String> next) {
        return new ServerProfile(id, name, description, basedOn, next);
    }
}
