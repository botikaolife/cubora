package com.mcserver.discordbot.game.move;

import com.mcserver.discordbot.game.SavedLocation;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

/** What another plugin has that Minecord can take over. */
final class Incoming {

    /** @param cents null when the other plugin has no money for them */
    record Person(UUID id, String name, Long cents, Map<String, SavedLocation> homes) { }

    private static final int MAX_NAME = 24;
    private static final int MAX_PROBLEMS = 200;

    final String from;
    final List<Person> people = new ArrayList<>();
    final Map<String, SavedLocation> warps = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
    final List<String> problems = new ArrayList<>();
    /** Homes and warps in worlds that are not loaded. */
    int lostPlaces;

    Incoming(String from) {
        this.from = from;
    }

    void problem(String text) {
        if (problems.size() < MAX_PROBLEMS) problems.add(text);
    }

    long homes() {
        return people.stream().mapToLong(p -> p.homes.size()).sum();
    }

    long accounts() {
        return people.stream().filter(p -> p.cents != null).count();
    }

    long money() {
        return people.stream().filter(p -> p.cents != null).mapToLong(Person::cents).sum();
    }

    /** A home or warp name as Minecord allows it; empty when nothing is left. */
    static String cleanName(String name) {
        String n = name.strip().replaceAll("[^A-Za-z0-9_-]", "_");
        return n.length() > MAX_NAME ? n.substring(0, MAX_NAME) : n;
    }
}
