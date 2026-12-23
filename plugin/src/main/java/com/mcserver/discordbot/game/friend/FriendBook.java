package com.mcserver.discordbot.game.friend;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Friendships and open friend requests in memory. A friendship always counts for both sides. No Bukkit types. Main thread only. */
public final class FriendBook {

    private final Map<UUID, Set<UUID>> friends = new HashMap<>();
    /** Who asked, by the player who was asked. */
    private final Map<UUID, Map<UUID, Long>> requests = new HashMap<>();
    private final Map<UUID, String> names = new HashMap<>();

    public void name(UUID uuid, String name) {
        names.put(uuid, name);
    }

    public String name(UUID uuid) {
        return names.getOrDefault(uuid, "someone");
    }

    public void befriend(UUID a, UUID b) {
        friends.computeIfAbsent(a, k -> new LinkedHashSet<>()).add(b);
        friends.computeIfAbsent(b, k -> new LinkedHashSet<>()).add(a);
        unrequest(a, b);
        unrequest(b, a);
    }

    public boolean unfriend(UUID a, UUID b) {
        boolean were = areFriends(a, b);
        if (were) {
            friends.get(a).remove(b);
            friends.get(b).remove(a);
        }
        return were;
    }

    public boolean areFriends(UUID a, UUID b) {
        return friends.getOrDefault(a, Set.of()).contains(b);
    }

    public List<UUID> of(UUID who) {
        return new ArrayList<>(friends.getOrDefault(who, Set.of()));
    }

    public int count(UUID who) {
        return friends.getOrDefault(who, Set.of()).size();
    }

    public void request(UUID from, UUID to, long at) {
        requests.computeIfAbsent(to, k -> new LinkedHashMap<>()).put(from, at);
    }

    public boolean unrequest(UUID from, UUID to) {
        Map<UUID, Long> open = requests.get(to);
        return open != null && open.remove(from) != null;
    }

    public boolean hasRequest(UUID from, UUID to) {
        return requests.getOrDefault(to, Map.of()).containsKey(from);
    }

    /** Who is waiting for an answer from {@code to}, oldest first. */
    public List<UUID> requestsTo(UUID to) {
        return new ArrayList<>(requests.getOrDefault(to, Map.of()).keySet());
    }

    /** Whom {@code from} asked without an answer yet. */
    public List<UUID> requestsFrom(UUID from) {
        List<UUID> out = new ArrayList<>();
        requests.forEach((to, open) -> { if (open.containsKey(from)) out.add(to); });
        return out;
    }

    /** One of {@code options} by the last known name (any case), or null. */
    public UUID named(List<UUID> options, String name) {
        for (UUID u : options) if (name(u).equalsIgnoreCase(name)) return u;
        return null;
    }
}
