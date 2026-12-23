package com.mcserver.discordbot.api;

import org.bukkit.Location;
import org.bukkit.entity.Player;

/** Says whether Minecord may use a place. Called on the main thread, often: answer fast. */
@FunctionalInterface
public interface LandGuard {

    enum Use {
        /** A player or faction wants to own the chunk. The place is where the player stands. */
        CLAIM,
        /** A random teleport would end here. */
        RANDOM_TELEPORT
    }

    /** False keeps Minecord out. */
    boolean allows(Player player, Location at, Use use);
}
