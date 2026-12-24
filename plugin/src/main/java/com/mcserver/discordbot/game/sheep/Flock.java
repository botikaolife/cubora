package com.mcserver.discordbot.game.sheep;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/** Who is a sheep and who looks for them in one round. Pure. */
final class Flock {

    /** How it stands. */
    enum End { RUNNING, SHEEP_WIN, SEEKERS_WIN }

    private final Set<UUID> sheep = new LinkedHashSet<>();
    /** Seekers, each with how many wrong sheep they may still hit. */
    private final Map<UUID, Integer> seekers = new HashMap<>();

    /** Draws the seekers; everyone else is a sheep. There is always at least one of each. */
    Flock(Collection<UUID> players, int wanted, int guesses, Random chance) {
        List<UUID> all = new ArrayList<>(players);
        if (all.size() < 2) throw new IllegalArgumentException("It takes two");
        java.util.Collections.shuffle(all, chance);
        int count = Math.max(1, Math.min(wanted, all.size() - 1));
        for (int i = 0; i < all.size(); i++) {
            if (i < count) seekers.put(all.get(i), guesses);
            else sheep.add(all.get(i));
        }
    }

    boolean isSheep(UUID player) {
        return sheep.contains(player);
    }

    boolean isSeeker(UUID player) {
        return seekers.containsKey(player);
    }

    Set<UUID> sheep() {
        return Set.copyOf(sheep);
    }

    Set<UUID> seekers() {
        return Set.copyOf(seekers.keySet());
    }

    /** A seeker hit a real sheep. Returns how many wrong hits they have left; with 0 they are out. */
    int missed(UUID seeker) {
        Integer left = seekers.get(seeker);
        if (left == null) return 0;
        if (left <= 1) seekers.remove(seeker);
        else seekers.put(seeker, left - 1);
        return left - 1;
    }

    /** Somebody is caught or gone. */
    void out(UUID player) {
        sheep.remove(player);
        seekers.remove(player);
    }

    End end() {
        if (sheep.isEmpty()) return End.SEEKERS_WIN;
        return seekers.isEmpty() ? End.SHEEP_WIN : End.RUNNING;
    }
}
