package com.mcserver.discordbot.community;

import java.util.Map;

/**
 * Fills in {@code {placeholders}} in welcome and goodbye templates.
 *
 * Known keys: {@code {mention}}, {@code {name}}, {@code {username}}, {@code {id}}, {@code {server}},
 * {@code {count}}, {@code {minecraft}} (the linked Minecraft name, or "not linked"). A key that is not known
 * is left exactly as typed, so a typo shows up instead of silently vanishing. A literal {@code \n} becomes a new line.
 */
public final class Placeholders {

    private Placeholders() { }

    public static String render(String template, Map<String, String> values) {
        if (template == null) return "";
        StringBuilder out = new StringBuilder(template.length() + 32);
        int i = 0;
        while (i < template.length()) {
            char c = template.charAt(i);
            if (c == '{') {
                int end = template.indexOf('}', i + 1);
                if (end > i + 1) {
                    String key = template.substring(i + 1, end).toLowerCase(java.util.Locale.ROOT);
                    String value = values.get(key);
                    if (value != null) {
                        out.append(value);
                        i = end + 1;
                        continue;
                    }
                }
            } else if (c == '\\' && i + 1 < template.length() && template.charAt(i + 1) == 'n') {
                out.append('\n');
                i += 2;
                continue;
            }
            out.append(c);
            i++;
        }
        return out.toString();
    }
}
