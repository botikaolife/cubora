package com.mcserver.discordbot.game.util;

import com.mcserver.discordbot.game.SavedLocation;

import java.util.Locale;

/** A saved location as one line of text, for tables that keep a place in a single column. Pure. */
public final class Places {

    private Places() { }

    public static String write(SavedLocation at) {
        return String.format(Locale.ROOT, "%.2f;%.2f;%.2f;%.1f;%.1f;%s", at.x(), at.y(), at.z(), at.yaw(), at.pitch(), at.world());
    }

    /** Null for an empty or damaged text. */
    public static SavedLocation read(String text) {
        if (text == null || text.isBlank()) return null;
        String[] p = text.split(";", 6);
        if (p.length != 6) return null;
        try {
            return new SavedLocation(p[5], Double.parseDouble(p[0]), Double.parseDouble(p[1]), Double.parseDouble(p[2]), Float.parseFloat(p[3]), Float.parseFloat(p[4]));
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
