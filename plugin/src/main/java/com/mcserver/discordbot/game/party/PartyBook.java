package com.mcserver.discordbot.game.party;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

/** Every party in memory. A party has exactly one leader, who is a member. No Bukkit types. Main thread only. */
public final class PartyBook {

    public static final class Party {
        public final long id;
        private UUID leader;
        private final Map<UUID, String> members = new LinkedHashMap<>();
        /** When members who are offline left the server, in seconds. */
        private final Map<UUID, Long> goneSince = new HashMap<>();

        private Party(long id, UUID leader) {
            this.id = id;
            this.leader = leader;
        }

        public UUID leader() { return leader; }

        public boolean leads(UUID uuid) { return leader.equals(uuid); }

        /** Uuid to name, in the order they joined. */
        public Map<UUID, String> members() { return java.util.Collections.unmodifiableMap(members); }

        public UUID named(String name) {
            for (Map.Entry<UUID, String> e : members.entrySet()) if (e.getValue().equalsIgnoreCase(name)) return e.getKey();
            return null;
        }
    }

    public record Seat(Party party, UUID uuid, String name) { }

    private final Map<Long, Party> parties = new HashMap<>();
    private final Map<UUID, Party> byPlayer = new HashMap<>();
    private long lastId;

    public Party create(UUID leader, String name) {
        Party p = new Party(++lastId, leader);
        parties.put(p.id, p);
        join(p, leader, name);
        return p;
    }

    public void join(Party p, UUID uuid, String name) {
        p.members.put(uuid, name);
        byPlayer.put(uuid, p);
    }

    public Party of(UUID uuid) { return byPlayer.get(uuid); }

    public Party byId(long id) { return parties.get(id); }

    public boolean together(UUID a, UUID b) {
        Party p = of(a);
        return p != null && p == of(b);
    }

    public void lead(Party p, UUID next) {
        if (p.members.containsKey(next)) p.leader = next;
    }

    /** Takes someone out. When the leader goes, the longest member who is online leads, else the longest member. */
    public void remove(Party p, UUID uuid) {
        if (p.members.remove(uuid) == null) return;
        p.goneSince.remove(uuid);
        byPlayer.remove(uuid);
        if (p.members.isEmpty()) {
            parties.remove(p.id);
        } else if (p.leader.equals(uuid)) {
            p.leader = p.members.keySet().stream().filter(u -> !p.goneSince.containsKey(u)).findFirst().orElseGet(() -> p.members.keySet().iterator().next());
        }
    }

    public void disband(Party p) {
        for (UUID u : p.members.keySet()) byPlayer.remove(u);
        p.members.clear();
        parties.remove(p.id);
    }

    public void gone(UUID uuid, long now) {
        Party p = of(uuid);
        if (p != null) p.goneSince.put(uuid, now);
    }

    public void back(UUID uuid, String name) {
        Party p = of(uuid);
        if (p == null) return;
        p.goneSince.remove(uuid);
        p.members.put(uuid, name);
    }

    /** Corrects who is offline after a time without join and quit events. */
    public void recheck(Predicate<UUID> online, long now) {
        for (Party p : parties.values()) {
            for (UUID u : p.members.keySet()) {
                if (online.test(u)) p.goneSince.remove(u);
                else p.goneSince.putIfAbsent(u, now);
            }
        }
    }

    /** Members who have been offline for at least {@code seconds}. */
    public List<Seat> overdue(long now, long seconds) {
        List<Seat> out = new ArrayList<>();
        for (Party p : parties.values()) {
            p.goneSince.forEach((u, since) -> { if (now - since >= seconds) out.add(new Seat(p, u, p.members.get(u))); });
        }
        return out;
    }
}
