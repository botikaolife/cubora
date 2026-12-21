package com.mcserver.discordbot.game.mode;

/** A setting that names worlds, comma separated; {@code *} means every world. Pure. */
public final class WorldList {

    private WorldList() { }

    public static boolean contains(String list, String world) {
        if (list == null || list.isBlank()) return false;
        for (String part : list.split(",")) {
            String name = part.strip();
            if (name.equals("*") || (!name.isEmpty() && name.equalsIgnoreCase(world))) return true;
        }
        return false;
    }
}
