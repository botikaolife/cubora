package com.mcserver.discordbot.api;

import org.bukkit.Location;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Minecord for other plugins. Get it when you need it and don't keep it, because an owner can switch it off:
 * <pre>{@code
 * MinecordApi minecord = Bukkit.getServicesManager().load(MinecordApi.class);
 * if (minecord != null) minecord.economy().ifPresent(money -> ...);
 * }</pre>
 * Call it on the main thread. Futures complete on the main thread too, so never block on one with {@code get()} or
 * {@code join()}: the server would wait for itself.
 */
public interface MinecordApi {

    /** Goes up when something here changes in a way that can break a plugin. */
    int VERSION = 1;

    default int version() {
        return VERSION;
    }

    /** True while this module runs. The names are those of {@code /settings}. An unknown name is false. */
    boolean isModuleRunning(String moduleId);

    /** Empty while the economy module is off. */
    Optional<MinecordEconomy> economy();

    /** The Discord account a player linked. */
    CompletableFuture<Optional<String>> discordId(UUID player);

    /** The player who linked this Discord account. */
    CompletableFuture<Optional<UUID>> minecraftId(String discordId);

    /** The name of a player's rank from ranks.yml. */
    Optional<String> rank(Player player);

    /** The name of a player's clan. */
    Optional<String> clan(UUID player);

    /** Who claimed the land at this place with {@code /claim}. */
    Optional<UUID> claimOwner(Location at);

    /**
     * The value of a {@code %minecord_...%} placeholder, given without the first part: {@code "balance"}. Null for an
     * unknown name. A value about an offline player can be empty the first time and known a moment later.
     */
    String placeholder(OfflinePlayer player, String name);

    /**
     * Lets your plugin keep Minecord out of places. Every guard is asked before land is claimed and before a random
     * teleport. One guard for each plugin; it goes away when your plugin is disabled.
     */
    void guardLand(Plugin plugin, LandGuard guard);
}
