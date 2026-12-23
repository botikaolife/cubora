package com.mcserver.discordbot.game.faction;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** Every faction in memory and the rules about land, power and relations. No Bukkit types. Main thread only. */
public final class FactionBook {

    public enum Role {
        MEMBER, OFFICER, LEADER;

        /** Officers and the leader invite, claim and set the home. */
        public boolean manages() {
            return this != MEMBER;
        }
    }

    public enum Relation { SAME, ALLY, NEUTRAL, ENEMY }

    public enum Claim { OK, OVERCLAIM, ALREADY_YOURS, NO_POWER, TAKEN }

    public record Member(UUID uuid, String name, Role role) { }

    public record Chunk(String world, int x, int z) { }

    /** Power at a moment; it grows back from there. */
    public record Power(int amount, long since) { }

    public record Link(long from, long to) { }

    public static final class Faction {
        public final long id;
        public final String name;
        public String home;
        private final Map<UUID, Member> members = new LinkedHashMap<>();

        public Faction(long id, String name, String home) {
            this.id = id;
            this.name = name;
            this.home = home;
        }

        public Collection<Member> members() {
            return members.values();
        }

        public Member member(UUID uuid) {
            return members.get(uuid);
        }

        public Member member(String called) {
            for (Member m : members.values()) if (m.name().equalsIgnoreCase(called)) return m;
            return null;
        }
    }

    private final Map<Long, Faction> factions = new LinkedHashMap<>();
    private final Map<UUID, Faction> byPlayer = new HashMap<>();
    private final Map<Chunk, Long> land = new HashMap<>();
    private final Map<UUID, Power> powers = new HashMap<>();
    /** True for an ally request or alliance, false for "we are enemies". */
    private final Map<Link, Boolean> links = new HashMap<>();

    public void clear() {
        factions.clear();
        byPlayer.clear();
        land.clear();
        powers.clear();
        links.clear();
    }

    // ---- factions and members

    public Faction add(long id, String name, String home) {
        Faction f = new Faction(id, name, home);
        factions.put(id, f);
        return f;
    }

    public void put(Faction f, Member m) {
        f.members.put(m.uuid(), m);
        byPlayer.put(m.uuid(), f);
    }

    public void remove(Faction f, UUID uuid) {
        f.members.remove(uuid);
        byPlayer.remove(uuid);
    }

    public void disband(Faction f) {
        factions.remove(f.id);
        for (UUID u : f.members.keySet()) byPlayer.remove(u);
        land.values().removeIf(id -> id == f.id);
        links.keySet().removeIf(l -> l.from() == f.id || l.to() == f.id);
    }

    public Faction of(UUID player) {
        return byPlayer.get(player);
    }

    public Faction byId(Long id) {
        return id == null ? null : factions.get(id);
    }

    public Faction byName(String name) {
        for (Faction f : factions.values()) if (f.name.equalsIgnoreCase(name)) return f;
        return null;
    }

    /** Most land first, then most members, then by name. */
    public List<Faction> ranked() {
        List<Faction> out = new ArrayList<>(factions.values());
        out.sort(Comparator.comparingInt((Faction f) -> -landOf(f)).thenComparingInt(f -> -f.members.size()).thenComparing(f -> f.name.toLowerCase(Locale.ROOT)));
        return out;
    }

    // ---- power

    public void power(UUID uuid, Power p) {
        powers.put(uuid, p);
    }

    /** One point returns every {@code minutes}; a player who never lost any has the most there is. */
    public int power(UUID uuid, long now, long max, long minutes) {
        Power p = powers.get(uuid);
        if (p == null) return (int) max;
        long back = Math.max(0, now - p.since()) / (Math.max(1, minutes) * 60);
        return (int) Math.min(max, p.amount() + back);
    }

    public int power(Faction f, long now, long max, long minutes) {
        int sum = 0;
        for (UUID u : f.members.keySet()) sum += power(u, now, max, minutes);
        return sum;
    }

    // ---- land

    public void own(Chunk c, long faction) {
        land.put(c, faction);
    }

    public void free(Chunk c) {
        land.remove(c);
    }

    public Faction at(Chunk c) {
        return byId(land.get(c));
    }

    public int landOf(Faction f) {
        int n = 0;
        for (long id : land.values()) if (id == f.id) n++;
        return n;
    }

    /** May this faction take a chunk? Someone else's only in a raid: enemies, and the owner holds more than its power. */
    public Claim claim(Faction f, Chunk c, boolean raids, long now, long max, long minutes) {
        Faction owner = at(c);
        if (owner == f) return Claim.ALREADY_YOURS;
        if (landOf(f) >= power(f, now, max, minutes)) return Claim.NO_POWER;
        if (owner == null) return Claim.OK;
        boolean weak = landOf(owner) > power(owner, now, max, minutes);
        return raids && weak && relation(f, owner) == Relation.ENEMY ? Claim.OVERCLAIM : Claim.TAKEN;
    }

    // ---- relations

    /** {@code ally} null removes what {@code from} said about {@code to}. */
    public void link(long from, long to, Boolean ally) {
        if (ally == null) links.remove(new Link(from, to));
        else links.put(new Link(from, to), ally);
    }

    /** Has {@code from} asked {@code to} for an alliance? */
    public boolean wantsAlly(Faction from, Faction to) {
        return Boolean.TRUE.equals(links.get(new Link(from.id, to.id)));
    }

    /** One side is enough to be enemies; both must agree to be allies. */
    public Relation relation(Faction a, Faction b) {
        if (a == null || b == null) return Relation.NEUTRAL;
        if (a == b) return Relation.SAME;
        Boolean ab = links.get(new Link(a.id, b.id));
        Boolean ba = links.get(new Link(b.id, a.id));
        if (Boolean.FALSE.equals(ab) || Boolean.FALSE.equals(ba)) return Relation.ENEMY;
        return Boolean.TRUE.equals(ab) && Boolean.TRUE.equals(ba) ? Relation.ALLY : Relation.NEUTRAL;
    }

    public List<String> names(Faction f, Relation wanted) {
        List<String> out = new ArrayList<>();
        for (Faction other : factions.values()) if (relation(f, other) == wanted) out.add(other.name);
        return out;
    }
}
