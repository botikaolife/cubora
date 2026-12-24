package com.mcserver.discordbot.game.hunt;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/** Who runs, who hunts and who is out in one round of Manhunt. Pure. */
final class Hunt {

    private final Set<UUID> runners;
    private final Set<UUID> hunters;
    private final Set<UUID> out = new HashSet<>();
    /** Runners who are not there, and the second at which that counts as being caught. */
    private final Map<UUID, Long> away = new HashMap<>();

    Hunt(Collection<UUID> runners, Collection<UUID> hunters) {
        this.runners = new LinkedHashSet<>(runners);
        this.hunters = new LinkedHashSet<>(hunters);
        this.hunters.removeAll(this.runners);
    }

    /** Draws who runs. At least one runs and at least one hunts. */
    static Set<UUID> draw(Collection<UUID> players, int count, Random chance) {
        List<UUID> order = new ArrayList<>(players);
        Collections.shuffle(order, chance);
        return new LinkedHashSet<>(order.subList(0, Math.max(1, Math.min(count, order.size() - 1))));
    }

    boolean possible() {
        return !runners.isEmpty() && !hunters.isEmpty();
    }

    boolean plays(UUID u) {
        return runners.contains(u) || hunters.contains(u);
    }

    boolean hunts(UUID u) {
        return hunters.contains(u);
    }

    /** Runs and was not caught yet. */
    boolean runs(UUID u) {
        return runners.contains(u) && !out.contains(u);
    }

    boolean isOut(UUID u) {
        return out.contains(u);
    }

    List<UUID> running() {
        return runners.stream().filter(this::runs).toList();
    }

    Set<UUID> hunters() {
        return Set.copyOf(hunters);
    }

    Set<UUID> all() {
        Set<UUID> all = new LinkedHashSet<>(runners);
        all.addAll(hunters);
        return all;
    }

    /** Someone who comes later can only hunt; who was caught stays out. */
    boolean joinLate(UUID u) {
        return !runners.contains(u) && hunters.add(u);
    }

    /** A runner died or gave up. True when it was one who still ran. */
    boolean caught(UUID u) {
        away.remove(u);
        return runs(u) && out.add(u);
    }

    /** Takes someone out of the round altogether. */
    void remove(UUID u) {
        runners.remove(u);
        hunters.remove(u);
        out.remove(u);
        away.remove(u);
    }

    boolean huntersWon() {
        return running().isEmpty();
    }

    /** Notes whether a runner is there. True when they were gone for longer than {@code patience} seconds. */
    boolean goneTooLong(UUID u, boolean there, long now, long patience) {
        if (there) {
            away.remove(u);
            return false;
        }
        return now >= away.computeIfAbsent(u, k -> now + patience);
    }
}
