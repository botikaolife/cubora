package com.mcserver.discordbot.game;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;

/** A location as stored in the database. The world is kept by name and resolved only when someone teleports. */
public record SavedLocation(String world, double x, double y, double z, float yaw, float pitch) {

    public static SavedLocation of(Location location) {
        World w = location.getWorld();
        if (w == null) throw new IllegalArgumentException("Location has no world");
        return new SavedLocation(w.getName(), location.getX(), location.getY(), location.getZ(),
                location.getYaw(), location.getPitch());
    }

    /** The live location, or null when that world no longer exists (deleted, renamed or not loaded). */
    public Location toLocation() {
        World w = Bukkit.getWorld(world);
        return w == null ? null : new Location(w, x, y, z, yaw, pitch);
    }

    public String describe() {
        return world + " " + Math.round(x) + ", " + Math.round(y) + ", " + Math.round(z);
    }
}
