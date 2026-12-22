package com.mcserver.discordbot.game.clan;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Every clan in memory. No Bukkit types. Main thread only, except {@link #tagOf}, which the chat thread reads. */
public final class ClanBook {

    public enum Role {
        MEMBER, OFFICER, LEADER;

        /** Officers and the leader invite, kick members and set homes. */
        public boolean manages() {
            return this != MEMBER;
        }

        public String label() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /** What a leader can switch for the whole clan. */
    public enum Flag {
        OPEN("open", "anyone can join without an invitation"),
        FRIENDLY_FIRE("friendlyfire", "members can hurt each other"),
        OFFICER_BANK("officerbank", "officers can take money out of the bank");

        private final String key;
        private final String meaning;

        Flag(String key, String meaning) {
            this.key = key;
            this.meaning = meaning;
        }

        public String key() { return key; }

        public String meaning() { return meaning; }

        public static Flag find(String key) {
            for (Flag f : values()) if (f.key.equalsIgnoreCase(key)) return f;
            return null;
        }
    }

    public enum Sort { LEVEL, MEMBERS, KILLS, BANK }

    public record Member(UUID uuid, String name, Role role) { }

    public static final class Clan {
        public final long id;
        public String name;
        public volatile String tag;
        public String description = "";
        public long bank;
        public long xp;
        public long kills;
        public final java.util.Set<Flag> flags = java.util.EnumSet.noneOf(Flag.class);
        /** Name (lower case) to place, in the order they were set. */
        public final Map<String, String> homes = new LinkedHashMap<>();
        private final Map<UUID, Member> members = new LinkedHashMap<>();

        public Clan(long id, String name, String tag) {
            this.id = id;
            this.name = name;
            this.tag = tag;
        }

        public Collection<Member> members() { return members.values(); }

        public Collection<UUID> uuids() { return members.keySet(); }

        public Member member(UUID uuid) { return members.get(uuid); }

        public Member member(String name) {
            for (Member m : members.values()) if (m.name().equalsIgnoreCase(name)) return m;
            return null;
        }

        public Member leader() {
            for (Member m : members.values()) if (m.role() == Role.LEADER) return m;
            return null;
        }

        public boolean is(Flag flag) { return flags.contains(flag); }
    }

    private final Map<Long, Clan> clans = new LinkedHashMap<>();
    private final Map<UUID, Clan> byPlayer = new ConcurrentHashMap<>();

    public Clan add(Clan clan) {
        clans.put(clan.id, clan);
        return clan;
    }

    public void put(Clan c, Member m) {
        c.members.put(m.uuid(), m);
        byPlayer.put(m.uuid(), c);
    }

    public void remove(Clan c, UUID uuid) {
        c.members.remove(uuid);
        byPlayer.remove(uuid);
    }

    public void disband(Clan c) {
        clans.remove(c.id);
        for (UUID u : c.members.keySet()) byPlayer.remove(u);
    }

    public Clan of(UUID player) { return byPlayer.get(player); }

    public Clan byId(long id) { return clans.get(id); }

    /** By name, else by tag. */
    public Clan find(String text) {
        for (Clan c : clans.values()) if (c.name.equalsIgnoreCase(text)) return c;
        for (Clan c : clans.values()) if (c.tag.equalsIgnoreCase(text)) return c;
        return null;
    }

    public Collection<Clan> all() { return clans.values(); }

    /** The tag of a player's clan, or "". Any thread. */
    public String tagOf(UUID player) {
        Clan c = byPlayer.get(player);
        return c == null ? "" : c.tag;
    }

    /** Highest first; ties by XP, then by name. */
    public List<Clan> ranked(Sort by) {
        Comparator<Clan> order = Comparator.comparingLong(c -> -score(c, by));
        List<Clan> out = new ArrayList<>(clans.values());
        out.sort(order.thenComparingLong(c -> -c.xp).thenComparing(c -> c.name.toLowerCase(Locale.ROOT)));
        return out;
    }

    private static long score(Clan c, Sort by) {
        return switch (by) {
            case LEVEL -> c.xp;
            case MEMBERS -> c.members.size();
            case KILLS -> c.kills;
            case BANK -> c.bank;
        };
    }
}
