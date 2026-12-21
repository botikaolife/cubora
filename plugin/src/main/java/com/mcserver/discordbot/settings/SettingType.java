package com.mcserver.discordbot.settings;

import java.util.Locale;

/** Value kinds the shared settings model understands. Values are stored as normalised text. */
public enum SettingType {
    BOOLEAN, INT, STRING;

    /**
     * Normalises {@code raw} for this type and checks the definition's limits.
     *
     * @throws SettingException when the value is not valid for this type or is outside min/max
     */
    String normalise(String key, String raw, long min, long max) {
        if (raw == null) throw new SettingException(key + ": a value is required.");
        switch (this) {
            case BOOLEAN: {
                String v = raw.trim().toLowerCase(Locale.ROOT);
                switch (v) {
                    case "true", "on", "yes", "enable", "enabled": return "true";
                    case "false", "off", "no", "disable", "disabled": return "false";
                    default: throw new SettingException(key + ": expected on/off (true/false), got \"" + raw + "\".");
                }
            }
            case INT: {
                long n;
                try {
                    n = Long.parseLong(raw.trim());
                } catch (NumberFormatException e) {
                    throw new SettingException(key + ": expected a whole number, got \"" + raw + "\".");
                }
                if (n < min || n > max) throw new SettingException(key + ": must be between " + min + " and " + max + ".");
                return Long.toString(n);
            }
            default: {
                if (raw.length() > max) throw new SettingException(key + ": at most " + max + " characters.");
                for (int i = 0; i < raw.length(); i++) {
                    if (Character.isISOControl(raw.charAt(i))) throw new SettingException(key + ": control characters are not allowed.");
                }
                return raw;
            }
        }
    }
}
