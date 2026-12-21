package com.mcserver.discordbot.game.util;

import java.util.regex.Pattern;

/** Validation for names players type (homes, warps, kits). */
public final class Names {

    private static final Pattern VALID = Pattern.compile("[A-Za-z0-9_-]{1,24}");

    private Names() { }

    public static boolean isValid(String name) {
        return name != null && VALID.matcher(name).matches();
    }
}
