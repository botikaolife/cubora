package com.mcserver.discordbot.game.perm;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mcserver.discordbot.db.Database;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class GroupBookTest {

    private static final UUID ANA = new UUID(0, 1);
    private static final long NOW = 1_000;
    /** Permissions the server knows, with what they bring along. */
    private static final Map<String, Map<String, Boolean>> KNOWN = Map.of(
            "shop.all", Map.of("shop.buy", true, "shop.sell", true, "shop.banned", false),
            "shop.buy", Map.of(), "shop.sell", Map.of(), "shop.banned", Map.of(), "fly", Map.of());

    private final GroupBook book = new GroupBook();

    private GroupBook.Group group(String name, int weight, String... rules) {
        GroupBook.Group g = new GroupBook.Group(name, weight);
        for (String r : rules) {
            String[] at = r.substring(1).split("@");
            g.put(new GroupBook.Rule(at[0], at.length > 1 ? at[1] : "", r.charAt(0) == '+'));
        }
        book.add(g);
        return g;
    }

    private void join(String group, long expires) {
        book.put(new GroupBook.Member(ANA, "Ana", group, "Staff", "", NOW, expires));
    }

    private Map<String, Boolean> in(String world) {
        return book.resolve(ANA, world, NOW, KNOWN.keySet(), KNOWN::get);
    }

    /** What Bukkit makes of it: one after the other, each with its children. */
    private static void bukkit(Map<String, Boolean> out, Map<String, Boolean> children, boolean invert) {
        children.forEach((node, value) -> {
            boolean v = value ^ invert;
            out.put(node, v);
            if (KNOWN.get(node) != null) bukkit(out, KNOWN.get(node), !v);
        });
    }

    @Test
    void heavierGroupsWinAndBukkitSeesTheSame() {
        group("member", 0, "+shop.all", "-fly").everyone = true;
        group("vip", 10, "+fly", "-shop.sell");
        group("jail", 90, "-shop.*");
        assertEquals(false, in("w").get("fly"));
        assertEquals(true, in("w").get("shop.sell"));
        assertEquals(false, in("w").get("shop.banned"), "a permission may take another one away");
        join("vip", 0);
        assertEquals(true, in("w").get("fly"));
        assertEquals(false, in("w").get("shop.sell"));
        assertEquals(true, in("w").get("shop.buy"));
        assertEquals(true, in("w").get("minecord.rank.vip"));
        for (String more : List.of("vip", "jail")) {
            join(more, 0);
            Map<String, Boolean> seen = new HashMap<>();
            bukkit(seen, in("w"), false);
            assertEquals(new HashMap<>(in("w")), seen, more);
        }
        assertEquals(false, in("w").get("shop.buy"));
    }

    @Test
    void worldsStarsAndNamedPermissions() {
        group("g", 1, "+*", "-fly", "+fly@sky", "-shop.all", "+shop.buy");
        join("g", 0);
        assertEquals(false, in("w").get("fly"), "a name beats a star");
        assertEquals(true, in("sky").get("fly"), "this world beats everywhere");
        assertEquals(true, in("w").get("shop.buy"), "named beats brought along");
        assertEquals(false, in("w").get("shop.sell"));
        Map<String, Boolean> seen = new HashMap<>();
        bukkit(seen, in("w"), false);
        assertEquals(new HashMap<>(in("w")), seen);
    }

    @Test
    void groupsBuildOnEachOtherButNeverInACircle() {
        GroupBook.Group a = group("a", 1, "+shop.buy", "-fly");
        GroupBook.Group b = group("b", 2, "+fly");
        GroupBook.Group c = group("c", 3);
        b.parents.add("a");
        c.parents.add("b");
        assertFalse(book.mayBuildOn(a, c));
        assertFalse(book.mayBuildOn(a, a));
        assertTrue(book.mayBuildOn(c, a));
        a.prefix = "A ";
        join("c", 0);
        assertEquals(true, in("w").get("shop.buy"));
        assertEquals(true, in("w").get("fly"));
        assertEquals("A ", book.text(ANA, NOW, g -> g.prefix));
        a.parents.add("c"); // even a circle from a hand-edited database ends
        assertEquals(3, book.chain(c).size());
        book.remove(b);
        assertTrue(c.parents.isEmpty());
        assertNull(in("w").get("fly"));
    }

    @Test
    void timeIsAddedAndRunsOut() {
        group("vip", 1, "+fly");
        assertEquals(0, GroupBook.expiry(null, NOW, 0));
        assertEquals(NOW + 50, GroupBook.expiry(null, NOW, 50));
        GroupBook.Member some = new GroupBook.Member(ANA, "Ana", "vip", "x", "", 0, NOW + 10);
        assertEquals(NOW + 60, GroupBook.expiry(some, NOW, 50));
        assertEquals(0, GroupBook.expiry(some, NOW, 0));
        assertEquals(0, GroupBook.expiry(new GroupBook.Member(ANA, "Ana", "vip", "x", "", 0, 0), NOW, 50), "forever stays forever");
        join("vip", NOW);
        assertTrue(in("w").isEmpty());
        assertEquals(1, book.ended(NOW).size());
        join("vip", NOW + 1);
        assertEquals(true, in("w").get("fly"));
        assertTrue(book.ended(NOW).isEmpty());
    }

    @Test
    void theDatabaseKeepsItAll() {
        try (Database db = Database.openInMemory()) {
            GroupStore store = new GroupStore(db);
            store.save("base", 0, "", "", "", true, NOW);
            store.save("vip", 5, "&6VIP ", "", "base", false, NOW);
            store.put("vip", new GroupBook.Rule("fly", "", true));
            store.put("vip", new GroupBook.Rule("fly", "", false));
            store.put("vip", new GroupBook.Rule("fly", "sky", true));
            GroupBook.Member m = new GroupBook.Member(ANA, "Ana", "vip", "Bob", "won it", NOW, NOW + 100);
            store.put(m, "GIVE", "Bob", NOW);
            store.put(m, "EXTEND", "Bob", NOW + 1);
            GroupBook read = store.load();
            assertEquals(List.of(m), read.of(ANA));
            assertEquals(2, read.group("VIP").rules().size());
            assertTrue(read.group("vip").parents.contains("base"));
            assertTrue(read.group("base").everyone);
            store.take(m, "END", "time", "", NOW + 200);
            store.put(m, "GIVE", "Bob", NOW + 300);
            store.delete("vip");
            assertTrue(store.load().of(ANA).isEmpty());
            assertEquals(List.of("GIVE", "END", "EXTEND", "GIVE"), new ArrayList<>(store.history(ANA, 10)).stream().map(GroupStore.Change::action).toList());
        }
    }
}
