package com.mcserver.discordbot.game.arena;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Who is still in a match, who went out when, and the final places. Pure. */
public final class Standing {

    private final GameKind game;
    private final Set<UUID> alive;
    private final List<UUID> out = new ArrayList<>();
    private final List<UUID> finished = new ArrayList<>();
    /** Hide-and-seek: the seekers the match began with. */
    private final Set<UUID> seekers = new LinkedHashSet<>();

    public Standing(GameKind game, Collection<UUID> players) {
        this.game = game;
        this.alive = new LinkedHashSet<>(players);
    }

    /** Hide-and-seek: seekers are not hiding, so they are not "alive". */
    public void seeker(UUID player) {
        if (alive.remove(player)) seekers.add(player);
    }

    public Set<UUID> alive() {
        return Collections.unmodifiableSet(alive);
    }

    public boolean isIn(UUID player) {
        return alive.contains(player);
    }

    /** False when the player was already out. */
    public boolean out(UUID player) {
        if (!alive.remove(player)) return false;
        out.add(player);
        return true;
    }

    /** A seeker who leaves gives up their share of a win. */
    public void drop(UUID player) {
        if (!out(player)) seekers.remove(player);
    }

    /** Parkour: the player reached the end. */
    public void finish(UUID player) {
        if (alive.remove(player)) finished.add(player);
    }

    /** True when nothing is left to decide. {@code seeking} is how many seekers are still playing. */
    public boolean decided(int seeking) {
        return switch (game) {
            case PARKOUR -> alive.isEmpty();
            case HIDESEEK -> alive.isEmpty() || seeking == 0;
            default -> alive.size() <= 1;
        };
    }

    /**
     * The places, best first; players in one group share a place. Two or more left standing when time runs out in a
     * last-one-standing game is a draw: the first group is then empty and they share second place.
     */
    public List<List<UUID>> places() {
        List<List<UUID>> places = new ArrayList<>();
        switch (game) {
            case PARKOUR -> {
                for (UUID u : finished) places.add(List.of(u));
                return places; // who did not finish has no place
            }
            case HIDESEEK -> places.add(List.copyOf(alive.isEmpty() ? seekers : alive));
            default -> {
                if (alive.size() > 1) places.add(List.of());
                if (!alive.isEmpty()) places.add(List.copyOf(alive));
            }
        }
        for (int i = out.size() - 1; i >= 0; i--) places.add(List.of(out.get(i)));
        return places;
    }

    /** Everyone sharing first place; empty for a draw or when nobody finished. */
    public List<UUID> winners() {
        List<List<UUID>> places = places();
        return places.isEmpty() ? List.of() : places.get(0);
    }

    /** How many seekers a hide-and-seek match of this size starts with. */
    public static int seekersFor(int players) {
        return Math.max(1, players / 6);
    }
}
