package com.mcserver.discordbot.game.teleport;

import com.mcserver.discordbot.api.LandGuard;
import com.mcserver.discordbot.game.GameConfig;
import com.mcserver.discordbot.game.economy.EconomyService;
import com.mcserver.discordbot.game.rank.RankManager;
import com.mcserver.discordbot.game.util.Money;
import com.mcserver.discordbot.game.hook.Outside;
import com.mcserver.discordbot.game.util.Msg;
import org.bukkit.Bukkit;
import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.WorldBorder;
import org.bukkit.block.Biome;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * /rtp (/wild): picks a random safe spot in a ring around the configured centre, loading chunks
 * asynchronously, then hands the result to {@link TeleportService}. The cooldown and the (optional)
 * cost only apply after a successful teleport.
 */
public final class RtpService {

    private static final int MAX_ATTEMPTS = 15;

    private final Plugin plugin;
    private final GameConfig config;
    private final TeleportService teleports;
    private final EconomyService economy;
    private final RankManager ranks;
    private final Outside outside;
    private final Set<UUID> searching = new HashSet<>();

    public RtpService(Plugin plugin, GameConfig config, TeleportService teleports, EconomyService economy,
                      RankManager ranks, Outside outside) {
        this.outside = outside;
        this.plugin = plugin;
        this.config = config;
        this.teleports = teleports;
        this.economy = economy;
        this.ranks = ranks;
    }

    public void start(Player player) {
        UUID uuid = player.getUniqueId();
        if (searching.contains(uuid)) {
            Msg.err(player, "Already searching for a spot - hold on.");
            return;
        }
        if (!teleports.checkCooldown(player, "rtp")) return;

        World world = resolveWorld(player);
        if (world == null) {
            Msg.err(player, "Random teleport only works in overworld-type worlds (it is not available in this world).");
            return;
        }
        long cost = costCents(player);
        if (cost > 0 && economy != null && config.economyEnabled() && !player.hasPermission("minecord.rtp.free")) {
            Long balance = economy.balanceIfAvailable(uuid);
            if (balance == null) {
                Msg.err(player, "Your balance is not loaded yet - try again in a moment.");
                return;
            }
            if (balance < cost) {
                Msg.err(player, "A random teleport costs " + Money.format(cost, config.currencySymbol()) + ".");
                return;
            }
        }
        searching.add(uuid);
        Msg.info(player, "Looking for a safe spot...");
        attempt(player, world, 1);
    }

    /** The world to search in, or null. Only overworld-type worlds (NORMAL) are supported: the Nether has a bedrock roof and the End is islands. */
    private World resolveWorld(Player player) {
        List<String> allowed = config.strings("rtp.worlds");
        World current = player.getWorld();
        World chosen = null;
        if (allowed.isEmpty()) {
            chosen = current;
        } else {
            for (String name : allowed) if (name.equalsIgnoreCase(current.getName())) chosen = current;
            if (chosen == null) chosen = Bukkit.getWorld(allowed.get(0)); // the first listed world is the fallback
        }
        return chosen != null && chosen.getEnvironment() == World.Environment.NORMAL ? chosen : null;
    }

    /** The cost for this player: their rank's {@code rtp-cost} when it sets one, else {@code gameplay.rtp.cost}. */
    private long costCents(Player player) {
        return ranks.rtpCostCents(player, config.decimal("rtp.cost", 0));
    }

    private void attempt(Player player, World world, int number) {
        if (!player.isOnline()) {
            searching.remove(player.getUniqueId());
            return;
        }
        if (number > MAX_ATTEMPTS) {
            searching.remove(player.getUniqueId());
            Msg.err(player, "Couldn't find a safe spot. Try again.");
            return;
        }
        int min = config.integer("rtp.min-radius", 500);
        int max = config.integer("rtp.max-radius", 5000);
        double centerX = config.decimal("rtp.center-x", world.getSpawnLocation().getX());
        double centerZ = config.decimal("rtp.center-z", world.getSpawnLocation().getZ());
        WorldBorder border = world.getWorldBorder();
        // Columns outside the world border are skipped before any chunk is loaded and do not use up an attempt.
        RtpPlanner.Point point = RtpPlanner.pick(ThreadLocalRandom.current(), min, max, centerX, centerZ,
                border.getCenter().getX(), border.getCenter().getZ(), border.getSize(), 50);
        if (point == null) {
            searching.remove(player.getUniqueId());
            Msg.err(player, "The random-teleport area is outside this world's border. An admin should check rtp.min-radius, rtp.max-radius and rtp.center-x/z.");
            return;
        }
        int x = point.x();
        int z = point.z();

        world.getChunkAtAsync(x >> 4, z >> 4).thenAccept(chunk -> Bukkit.getScheduler().runTask(plugin, () -> {
            try {
                if (!player.isOnline()) {
                    searching.remove(player.getUniqueId());
                    return;
                }
                int y = world.getHighestBlockYAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES) + 1;
                Location spot = new Location(world, x + 0.5, y, z + 0.5, player.getLocation().getYaw(), 0f);
                if (!isAcceptableBiome(spot) || !SafeLocation.isSafe(spot) || !outside.allows(player, spot, LandGuard.Use.RANDOM_TELEPORT)) {
                    attempt(player, world, number + 1);
                    return;
                }
                searching.remove(player.getUniqueId());
                go(player, spot);
            } catch (RuntimeException error) {
                // Never leave the player stuck in "already searching".
                searching.remove(player.getUniqueId());
                plugin.getLogger().warning("Random teleport failed: " + error);
                Msg.err(player, "Random teleport failed. Try again.");
            }
        })).exceptionally(error -> {
            Bukkit.getScheduler().runTask(plugin, () -> attempt(player, world, number + 1));
            return null;
        });
    }

    private boolean isAcceptableBiome(Location spot) {
        Biome biome = spot.getBlock().getBiome();
        String key = biome.getKey().getKey();
        return !key.contains("ocean") && !key.contains("river") && !key.equals("the_void");
    }

    private void go(Player player, Location spot) {
        long cost = costCents(player);
        boolean charge = cost > 0 && economy != null && config.economyEnabled() && !player.hasPermission("minecord.rtp.free");
        String where = "X " + spot.getBlockX() + ", Z " + spot.getBlockZ();
        teleports.teleport(player, spot, "rtp", "a random spot (" + where + ")", false, () -> {
            if (!charge) return;
            economy.withdrawAsync(player.getUniqueId(), cost, "rtp", "Random teleport", ok -> {
                if (ok) {
                    Msg.info(player, "Charged " + Money.format(cost, config.currencySymbol()) + " for the teleport.");
                } else {
                    // The balance was enough when the search started; money spent during the warm-up lands here.
                    plugin.getLogger().warning("Random teleport for " + player.getName() + " could not be charged ("
                            + Money.format(cost, config.currencySymbol()) + "): not enough money at arrival.");
                    Msg.err(player, "The teleport cost of " + Money.format(cost, config.currencySymbol()) + " could not be charged.");
                }
            });
        });
    }

    public void shutdown() {
        searching.clear();
    }
}
