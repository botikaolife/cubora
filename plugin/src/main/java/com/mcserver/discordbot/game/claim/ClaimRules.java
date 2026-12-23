package com.mcserver.discordbot.game.claim;

import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/** Pure claim rules, unit tested without a server. A claim is one chunk in one world. */
public final class ClaimRules {

    /** Flags an owner can switch on for their claims. Off by default: claims protect everything. */
    public static final List<String> FLAGS = List.of("pvp", "explosions", "containers");

    private ClaimRules() { }

    public static String key(String world, int cx, int cz) {
        return world.toLowerCase(Locale.ROOT) + ":" + cx + ":" + cz;
    }

    /** May {@code actor} build in (or open containers of) a claim owned by {@code owner}? */
    public static boolean mayBuild(UUID owner, Set<UUID> trusted, UUID actor, boolean bypass) {
        if (owner == null || bypass) return true;
        return owner.equals(actor) || (trusted != null && trusted.contains(actor));
    }

    /** May {@code actor} open a container in the claim? Public containers (the {@code containers} flag) let anyone. */
    public static boolean mayOpen(UUID owner, Set<UUID> trusted, Set<String> flags, UUID actor, boolean bypass) {
        return mayBuild(owner, trusted, actor, bypass) || (flags != null && flags.contains("containers"));
    }

    /** Whether a player with {@code owned} chunks may claim one more. {@code max} below 0 means unlimited. */
    public static boolean underLimit(int owned, long max, boolean unlimited) {
        return unlimited || max < 0 || owned < max;
    }

    /** Stored flag text ({@code "pvp,containers"}) to a set; unknown words are dropped. */
    public static Set<String> parseFlags(String raw) {
        Set<String> out = new TreeSet<>();
        if (raw == null) return out;
        for (String part : raw.split(",")) {
            String f = part.strip().toLowerCase(Locale.ROOT);
            if (FLAGS.contains(f)) out.add(f);
        }
        return out;
    }

    public static String flagText(Collection<String> flags) {
        return String.join(",", new TreeSet<>(flags));
    }
}
