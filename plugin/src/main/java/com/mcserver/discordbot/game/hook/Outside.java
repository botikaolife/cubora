package com.mcserver.discordbot.game.hook;

import com.mcserver.discordbot.api.LandGuard;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * What other plugins add to Minecord. Modules ask here and never know which plugin answers; without one, every answer
 * is the harmless one. Only the hooks change it.
 */
public final class Outside {

    /** The two corners of a player's selection. */
    public record Selection(Location low, Location high) { }

    static final BiFunction<Player, String, String> NO_TEXT = (player, text) -> text;
    static final Function<UUID, String> NOTHING = player -> "";
    static final Function<UUID, Set<String>> NO_GROUPS = player -> Set.of();

    volatile BiFunction<Player, String, String> text = NO_TEXT;
    volatile Function<UUID, String> prefix = NOTHING;
    volatile Function<UUID, String> suffix = NOTHING;
    /** Those of Minecord's own groups, for players another plugin says nothing about. */
    private volatile Function<UUID, String> ownPrefix = NOTHING;
    private volatile Function<UUID, String> ownSuffix = NOTHING;
    volatile Function<UUID, Set<String>> groups = NO_GROUPS;
    volatile Predicate<UUID> bedrock = player -> false;
    volatile java.util.function.BooleanSupplier typedAnswers = () -> false;
    /** Null while WorldEdit is not connected. */
    volatile Function<Player, Selection> selection;
    private final Map<Plugin, LandGuard> guards = new LinkedHashMap<>();

    /** Fills {@code %...%}, {@code {prefix}} and {@code {suffix}} in a text the owner wrote. Never give it what a player wrote. Any thread. */
    public String fill(Player player, String ownersText) {
        String t = ownersText;
        if (t.contains("{prefix}")) t = t.replace("{prefix}", first(prefix, ownPrefix, player));
        if (t.contains("{suffix}")) t = t.replace("{suffix}", first(suffix, ownSuffix, player));
        return t.indexOf('%') < 0 ? t : text.apply(player, t);
    }

    private static String first(Function<UUID, String> one, Function<UUID, String> two, Player player) {
        String text = one.apply(player.getUniqueId());
        return text.isEmpty() ? two.apply(player.getUniqueId()) : text;
    }

    public void ownTexts(Function<UUID, String> prefix, Function<UUID, String> suffix) {
        ownPrefix = prefix;
        ownSuffix = suffix;
    }

    /** Lower-case names of the permission groups someone online is in. */
    public Set<String> groups(UUID player) {
        return groups.apply(player);
    }

    public boolean isBedrock(UUID player) {
        return bedrock.test(player);
    }

    /** True when this player can't click in chat and should be told what to type. */
    public boolean mustType(Player player) {
        return typedAnswers.getAsBoolean() && isBedrock(player.getUniqueId());
    }

    public boolean hasSelections() {
        return selection != null;
    }

    /** What the player selected, or null. */
    public Selection selection(Player player) {
        Function<Player, Selection> from = selection;
        return from == null ? null : from.apply(player);
    }

    /** Main thread, like {@link #allows}. */
    public void guard(Plugin plugin, LandGuard guard) {
        guards.put(plugin, guard);
    }

    public void unguard(Plugin plugin) {
        guards.remove(plugin);
    }

    /** False when any plugin keeps this place for itself. A guard that fails counts as a no. */
    public boolean allows(Player player, Location at, LandGuard.Use use) {
        for (Map.Entry<Plugin, LandGuard> g : guards.entrySet()) {
            try {
                if (!g.getValue().allows(player, at, use)) return false;
            } catch (RuntimeException | LinkageError e) {
                g.getKey().getLogger().warning("Minecord asked whether a place may be used and got an error: " + e);
                return false;
            }
        }
        return true;
    }
}
