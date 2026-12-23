package com.mcserver.discordbot.game.rank;

import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Optional;

/**
 * Loads {@code plugins/Minecord/ranks.yml} and answers "which rank is this player in, and what does it change".
 * All parsing and all limit rules live in the pure {@link RankFile}, {@link RankSet} and {@link RankLimits}; this
 * class only reads the file and asks Bukkit which rank permissions the player holds.
 *
 * <p>Ranks are not a module: with no ranks loaded every method returns the {@code config.yml} value it is given, so
 * a server that never edits {@code ranks.yml} sees no change. The rank is looked up on every call (a handful of
 * permission checks), so a permission change applies to the next command without a cache to invalidate.
 */
public final class RankManager {

    private final Plugin plugin;
    private volatile RankSet ranks = RankSet.EMPTY;

    /** Groups of a permission plugin: one with the name of a rank gives that rank. */
    private volatile java.util.function.Function<java.util.UUID, java.util.Set<String>> groups = player -> java.util.Set.of();

    public RankManager(Plugin plugin) {
        this.plugin = plugin;
    }

    /**
     * Reads ranks.yml. Returns false, and keeps the ranks already loaded, when the file cannot be read at all (a YAML
     * syntax error or a repeated key): a typo must not drop every rank limit on a running server.
     */
    public boolean reload() {
        File file = new File(plugin.getDataFolder(), "ranks.yml");
        if (!file.exists()) plugin.saveResource("ranks.yml", false);
        RankSet loaded;
        try {
            String text = Files.readString(file.toPath(), StandardCharsets.UTF_8);
            loaded = RankFile.parse(text, plugin.getLogger()::warning);
        } catch (IOException | IllegalArgumentException e) {
            plugin.getLogger().warning("ranks.yml could not be read (" + e.getMessage() + "). Keeping the "
                    + ranks.ranks().size() + " rank(s) that were already loaded.");
            return false;
        }
        ranks = loaded;
        plugin.getLogger().info("Loaded " + loaded.ranks().size() + " rank(s).");
        return true;
    }

    /** The rank this player is in right now, or empty (no rank permission held and no default rank). */
    public Optional<Rank> rankOf(Player player) {
        RankSet current = ranks;
        if (current.isEmpty()) return Optional.empty();
        java.util.Set<String> in = groups.apply(player.getUniqueId());
        java.util.function.Predicate<String> holds = RankLimits.holder(player::isPermissionSet, player::hasPermission);
        return current.resolve(node -> holds.test(node) || in.contains(node.substring(Rank.PERMISSION_PREFIX.length())));
    }

    /** Lower-case group names per online player. */
    public void groups(java.util.function.Function<java.util.UUID, java.util.Set<String>> of) {
        this.groups = of;
    }

    public RankSet all() {
        return ranks;
    }

    // ---- effective limits: the rank's value, or the config.yml value passed in

    /** Homes before {@code minecord.homes.<n>} permissions are added; -1 = unlimited. */
    public int homeBase(Player player, int configDefault) {
        return RankLimits.homes(rankOf(player), configDefault);
    }

    public int warmup(Player player, int configSeconds) {
        return RankLimits.warmup(rankOf(player), configSeconds);
    }

    public int cooldown(Player player, String kind, int configSeconds) {
        return RankLimits.cooldown(rankOf(player), kind, configSeconds);
    }

    /** Random-teleport cost in cents (0 = free). {@code configCost} is {@code gameplay.rtp.cost}. */
    public long rtpCostCents(Player player, double configCost) {
        return RankLimits.rtpCostCents(rankOf(player), configCost);
    }
}
