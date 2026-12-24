package com.mcserver.discordbot.cross;

import java.util.Locale;

/** What a Discord role looks like next to a name in Minecraft. Pure. */
final class TagRules {

    private static final int MAX_NAME = 16;

    private TagRules() { }

    /** A role name without the emoji and ornaments Minecraft cannot draw; empty when nothing readable is left. */
    static String label(String roleName) {
        StringBuilder out = new StringBuilder();
        roleName.codePoints()
                .filter(c -> Character.isLetterOrDigit(c) && c < 0x2000 || c == ' ' || "+-_.'&!".indexOf(c) >= 0)
                .forEach(out::appendCodePoint);
        String clean = out.toString().replaceAll("\\s+", " ").strip();
        if (clean.codePoints().noneMatch(Character::isLetterOrDigit)) return "";
        return clean.length() > MAX_NAME ? clean.substring(0, MAX_NAME).strip() : clean;
    }

    /** The scoreboard team of a role. Teams sort by name in the TAB list, so a higher role gets a lower number. */
    static String team(int position, String roleId) {
        int order = 99 - Math.max(0, Math.min(99, position));
        String tail = roleId.length() > 8 ? roleId.substring(roleId.length() - 8) : roleId;
        return String.format(Locale.ROOT, "cbr%02d%s", order, tail);
    }
}
