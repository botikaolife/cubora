package com.mcserver.discordbot.game.arena;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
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
    /** Team games: who plays for which side, the points of both sides and how many are needed. */
    private final Map<UUID, Side> sides;
    private final int[] points = new int[2];
    private final int goal;
    /** Team games: who went away before the end. They don't share the place of their team. */
    private final List<UUID> gone = new ArrayList<>();

    public Standing(GameKind game, Collection<UUID> players) {
        this(game, players, Map.of(), 0);
    }

    public Standing(GameKind game, Collection<UUID> players, Map<UUID, Side> sides, int goal) {
        this.game = game;
        this.alive = new LinkedHashSet<>(players);
        this.sides = Map.copyOf(sides);
        this.goal = goal;
    }

    public Side side(UUID player) {
        return sides.get(player);
    }

    public void point(Side side) {
        points[side.ordinal()]++;
    }

    /** Points of a team, or how many of it are left in a game without points. */
    public int score(Side side) {
        return game.respawns() ? points[side.ordinal()] : left(side);
    }

    private int left(Side side) {
        return (int) alive.stream().filter(u -> sides.get(u) == side).count();
    }

    /** The team that is ahead: the only one left, or the one with the higher score. Null when they are equal. */
    public Side leading() {
        int red = left(Side.RED);
        int blue = left(Side.BLUE);
        if (red > 0 && blue > 0) {
            red = score(Side.RED);
            blue = score(Side.BLUE);
        }
        return red == blue ? null : red > blue ? Side.RED : Side.BLUE;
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
        else if (game.teams()) gone.add(player);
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
            case TEAMFIGHT, TDM, CTF -> left(Side.RED) == 0 || left(Side.BLUE) == 0 || goal > 0 && Math.max(points[0], points[1]) >= goal;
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
            case TEAMFIGHT, TDM, CTF -> {
                Side won = leading();
                places.add(won == null ? List.of() : team(won));
                List<UUID> rest = new ArrayList<>(won == null ? team(Side.RED) : List.of());
                rest.addAll(team(won == null ? Side.BLUE : won.other()));
                if (!rest.isEmpty()) places.add(rest);
                for (int i = gone.size() - 1; i >= 0; i--) places.add(List.of(gone.get(i)));
                return places;
            }
            default -> {
                if (alive.size() > 1) places.add(List.of());
                if (!alive.isEmpty()) places.add(List.copyOf(alive));
            }
        }
        for (int i = out.size() - 1; i >= 0; i--) places.add(List.of(out.get(i)));
        return places;
    }

    /** Everyone of a team who stayed to the end, also when they were beaten before it. */
    private List<UUID> team(Side side) {
        List<UUID> out = new ArrayList<>();
        for (Map.Entry<UUID, Side> e : sides.entrySet()) if (e.getValue() == side && !gone.contains(e.getKey())) out.add(e.getKey());
        return out;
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
