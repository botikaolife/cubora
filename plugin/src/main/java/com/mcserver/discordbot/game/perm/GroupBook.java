package com.mcserver.discordbot.game.perm;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Function;

/** Every permission group and who is in it, and what that adds up to for one player. Pure. Main thread only. */
public final class GroupBook {

    public static final int MAX_WEIGHT = 10_000;

    /** @param world empty = everywhere @param allow false = the permission is taken away */
    public record Rule(String node, String world, boolean allow) { }

    /** @param expires epoch seconds, 0 = never */
    public record Member(UUID uuid, String name, String group, String by, String reason, long since, long expires) {
        public boolean timed() {
            return expires > 0;
        }
    }

    public static final class Group {
        public final String name;
        public int weight;
        public String prefix = "";
        public String suffix = "";
        public final Set<String> parents = new LinkedHashSet<>();
        /** Everyone is in it. */
        public boolean everyone;
        /** By node and world, so a permission is allowed or taken away, never both. */
        private final Map<String, Rule> rules = new TreeMap<>();

        public Group(String name, int weight) {
            this.name = name;
            this.weight = weight;
        }

        public Collection<Rule> rules() {
            return List.copyOf(rules.values());
        }

        public void put(Rule r) {
            rules.put(r.node + " " + r.world, r);
        }

        public Rule remove(String node, String world) {
            return rules.remove(node + " " + world);
        }
    }

    private final Map<String, Group> groups = new TreeMap<>();
    private final Map<UUID, Map<String, Member>> members = new LinkedHashMap<>();

    public static String key(String name) {
        return name.toLowerCase(Locale.ROOT);
    }

    // ---- groups

    public Collection<Group> groups() {
        List<Group> all = new ArrayList<>(groups.values());
        all.sort(Comparator.comparingInt((Group g) -> -g.weight).thenComparing(g -> g.name));
        return all;
    }

    public Group group(String name) {
        return groups.get(key(name));
    }

    public void add(Group g) {
        groups.put(g.name, g);
    }

    /** Takes the group away, also from its members and from groups that build on it. */
    public void remove(Group g) {
        groups.remove(g.name);
        for (Group other : groups.values()) other.parents.remove(g.name);
        for (Map<String, Member> of : members.values()) of.remove(g.name);
    }

    /** True when {@code child} may build on {@code parent}: no group builds on itself in the end. */
    public boolean mayBuildOn(Group child, Group parent) {
        return !chain(parent).contains(child);
    }

    /** The group and everything it builds on, the furthest first, so what comes later counts more. */
    public List<Group> chain(Group g) {
        LinkedHashSet<Group> out = new LinkedHashSet<>();
        walk(g, out, new HashSet<>());
        return new ArrayList<>(out);
    }

    private void walk(Group g, Set<Group> out, Set<Group> seen) {
        if (!seen.add(g)) return;
        List<Group> parents = new ArrayList<>();
        for (String p : g.parents) if (groups.get(p) != null) parents.add(groups.get(p));
        parents.sort(LIGHT_FIRST);
        for (Group p : parents) walk(p, out, seen);
        out.add(g);
    }

    private static final Comparator<Group> LIGHT_FIRST = Comparator.comparingInt((Group g) -> g.weight).thenComparing(g -> g.name, Comparator.reverseOrder());

    // ---- members

    public void put(Member m) {
        members.computeIfAbsent(m.uuid(), k -> new TreeMap<>()).put(m.group(), m);
    }

    public Member member(UUID uuid, String group) {
        return members.getOrDefault(uuid, Map.of()).get(group);
    }

    public Member take(UUID uuid, String group) {
        Map<String, Member> of = members.get(uuid);
        return of == null ? null : of.remove(group);
    }

    public List<Member> of(UUID uuid) {
        return List.copyOf(members.getOrDefault(uuid, Map.of()).values());
    }

    public List<Member> in(String group) {
        List<Member> out = new ArrayList<>();
        for (Map<String, Member> of : members.values()) if (of.containsKey(group)) out.add(of.get(group));
        out.sort(Comparator.comparing(m -> m.name().toLowerCase(Locale.ROOT)));
        return out;
    }

    public List<Member> ended(long now) {
        List<Member> out = new ArrayList<>();
        for (Map<String, Member> of : members.values()) for (Member m : of.values()) if (m.timed() && m.expires() <= now) out.add(m);
        return out;
    }

    /**
     * How long a membership lasts after giving it again: time is added to time that is left, and what lasts forever
     * keeps lasting forever. {@code seconds} 0 = forever.
     */
    public static long expiry(Member before, long now, long seconds) {
        if (seconds == 0 || before != null && !before.timed()) return 0;
        return Math.max(now, before == null ? 0 : before.expires()) + seconds;
    }

    // ---- what it adds up to

    /** The groups a player is in without counting what those build on, the lightest first. */
    public List<Group> direct(UUID uuid, long now) {
        Set<Group> out = new LinkedHashSet<>();
        for (Group g : groups.values()) if (g.everyone) out.add(g);
        for (Member m : of(uuid)) if ((!m.timed() || m.expires() > now) && groups.get(m.group()) != null) out.add(groups.get(m.group()));
        List<Group> sorted = new ArrayList<>(out);
        sorted.sort(LIGHT_FIRST);
        return sorted;
    }

    /** All groups of a player, the least important first. */
    public Set<Group> all(UUID uuid, long now) {
        Set<Group> out = new LinkedHashSet<>();
        for (Group g : direct(uuid, now)) {
            for (Group c : chain(g)) {
                out.remove(c); // counts where it comes last
                out.add(c);
            }
        }
        return out;
    }

    /** The heaviest group's text that is not empty, through what it builds on. */
    public String text(UUID uuid, long now, Function<Group, String> which) {
        String found = "";
        for (Group g : all(uuid, now)) if (!which.apply(g).isEmpty()) found = which.apply(g);
        return found;
    }

    /**
     * Every permission a player gets or loses in a world. Heavier groups win over lighter ones and a group over what it
     * builds on; inside a group a rule for this world wins over one for everywhere, and a full name over one with
     * {@code *}. The order matters: Bukkit applies them one after the other, together with their children.
     *
     * @param children the permissions a permission brings along, null for one the server does not know
     */
    public Map<String, Boolean> resolve(UUID uuid, String world, long now, Collection<String> registered, Function<String, Map<String, Boolean>> children) {
        Map<String, Boolean> out = new LinkedHashMap<>();
        for (Group g : all(uuid, now)) {
            set(out, "minecord.rank." + g.name, true);
            for (String where : new String[] {"", world}) {
                List<Rule> rules = new ArrayList<>();
                for (Rule r : g.rules.values()) if (r.world.equalsIgnoreCase(where)) rules.add(r);
                if (where.equals(world)) rules.removeIf(r -> r.world.isEmpty());
                rules.stream().filter(r -> wild(r.node)).sorted(Comparator.comparingInt(r -> r.node.length())).forEach(r -> {
                    String start = r.node.substring(0, r.node.length() - 1);
                    for (String node : registered) if (node.startsWith(start)) expand(out, node, r.allow, children, new HashSet<>());
                    set(out, r.node, r.allow);
                });
                named(out, rules.stream().filter(r -> !wild(r.node)).toList(), children);
            }
        }
        return out;
    }

    /** A permission named outright beats one that only comes along with another, so those that bring others go first. */
    private static void named(Map<String, Boolean> out, List<Rule> rules, Function<String, Map<String, Boolean>> children) {
        Map<Rule, Integer> broughtBy = new LinkedHashMap<>();
        for (Rule r : rules) broughtBy.put(r, 0);
        for (Rule r : rules) {
            Map<String, Boolean> along = new LinkedHashMap<>();
            expand(along, r.node, true, children, new HashSet<>());
            for (Rule other : rules) if (other != r && along.containsKey(other.node)) broughtBy.merge(other, 1, Integer::sum);
        }
        rules.stream().sorted(Comparator.comparing(broughtBy::get)).forEach(r -> expand(out, r.node, r.allow, children, new HashSet<>()));
    }

    public static boolean wild(String node) {
        return node.endsWith("*");
    }

    private static void expand(Map<String, Boolean> out, String node, boolean value, Function<String, Map<String, Boolean>> children, Set<String> seen) {
        if (!seen.add(node)) return;
        set(out, node, value);
        Map<String, Boolean> more = children.apply(node);
        if (more != null) more.forEach((child, with) -> expand(out, key(child), with == value, children, seen));
    }

    /** Puts it last, also when it was there already. */
    private static void set(Map<String, Boolean> out, String node, boolean value) {
        out.remove(node);
        out.put(node, value);
    }
}
