package com.mcserver.discordbot.game.group;

import com.mcserver.discordbot.db.Database;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiPredicate;

/**
 * What each player allows others to do: friend requests, party and clan invitations, seeing that they are online, and
 * friends teleporting to them. Only choices that differ from the default are stored. Shared by the friends, parties
 * and clans modules; each loads it when it starts. Main thread only, apart from the writes.
 */
public final class Privacy {

    public enum Choice {
        FRIEND_REQUESTS("requests", List.of("everyone", "nobody"), "who may send you friend requests"),
        FRIEND_ONLINE("online", List.of("on", "off"), "friends see when you join, leave and are online"),
        FRIEND_TELEPORT("teleport", List.of("ask", "allow", "off"), "whether friends may teleport to you"),
        PARTY_INVITES("party", List.of("everyone", "friends", "nobody"), "who may invite you to a party"),
        CLAN_INVITES("clan", List.of("everyone", "friends", "nobody"), "who may invite you to a clan");

        private final String key;
        private final List<String> options;
        private final String meaning;

        Choice(String key, List<String> options, String meaning) {
            this.key = key;
            this.options = options;
            this.meaning = meaning;
        }

        public String key() { return key; }

        /** The allowed values, the default first. */
        public List<String> options() { return options; }

        public String meaning() { return meaning; }

        public static Choice find(String key) {
            for (Choice c : values()) if (c.key.equalsIgnoreCase(key)) return c;
            return null;
        }

    }

    private record Key(UUID uuid, Choice choice) { }

    private final Database db;
    private final Map<Key, String> chosen = new HashMap<>();
    private BiPredicate<UUID, UUID> friends = (a, b) -> false;

    public Privacy(Database db) {
        this.db = db;
    }

    /** Who counts as a friend; nobody while the friends module is off. */
    public void friends(BiPredicate<UUID, UUID> test) {
        this.friends = test;
    }

    /** Blocking; called while a module starts. */
    public void load() {
        Map<Key, String> fresh = new HashMap<>();
        db.query("SELECT uuid, choice, value FROM mc_social_privacy", r -> {
            Choice c = Choice.find(r.getString(2));
            if (c != null && c.options().contains(r.getString(3))) fresh.put(new Key(UUID.fromString(r.getString(1)), c), r.getString(3));
            return 0;
        });
        chosen.clear();
        chosen.putAll(fresh);
    }

    public String get(UUID uuid, Choice choice) {
        return chosen.getOrDefault(new Key(uuid, choice), choice.options().get(0));
    }

    /** False when the value is not one of the choices. */
    public boolean set(UUID uuid, Choice choice, String raw) {
        String value = raw.toLowerCase(Locale.ROOT);
        if (!choice.options().contains(value)) return false;
        if (value.equals(choice.options().get(0))) {
            chosen.remove(new Key(uuid, choice));
            db.async(() -> db.update("DELETE FROM mc_social_privacy WHERE uuid = ? AND choice = ?", uuid.toString(), choice.key()));
        } else {
            chosen.put(new Key(uuid, choice), value);
            db.async(() -> db.update("INSERT INTO mc_social_privacy(uuid, choice, value) VALUES (?,?,?)"
                    + " ON CONFLICT(uuid, choice) DO UPDATE SET value = excluded.value", uuid.toString(), choice.key(), value));
        }
        return true;
    }

    /** May {@code from} send {@code to} this kind of request or invitation? */
    public boolean allows(UUID to, Choice choice, UUID from) {
        return switch (get(to, choice)) {
            case "everyone" -> true;
            case "friends" -> friends.test(to, from);
            default -> false;
        };
    }
}
