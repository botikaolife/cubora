package com.mcserver.discordbot.util;

import java.util.regex.Pattern;

/** Small helpers for validating values read from config.yml. */
public final class ConfigValidator {

    private static final Pattern SNOWFLAKE = Pattern.compile("\\d{15,20}");

    private ConfigValidator() { }

    /** True for a blank value (feature disabled) or a plausible Discord snowflake ID. */
    public static boolean isValidOptionalId(String value) {
        return value == null || value.isBlank() || SNOWFLAKE.matcher(value.trim()).matches();
    }

    /** A usable command prefix: 1-5 visible characters, no whitespace. */
    public static boolean isValidPrefix(String value) {
        return value != null && !value.isBlank() && value.trim().length() <= 5
                && value.trim().chars().noneMatch(Character::isWhitespace);
    }

    /** Returns the trimmed ID, or "" if it is blank or invalid. */
    public static String cleanId(String value) {
        return isValidOptionalId(value) && value != null ? value.trim() : "";
    }
}
