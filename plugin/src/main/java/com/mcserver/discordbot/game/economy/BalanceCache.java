package com.mcserver.discordbot.game.economy;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Balances of online players. Loads run on the database thread and can finish after the player has quit,
 * so a balance is only kept while its player is marked online. Thread-safe.
 */
final class BalanceCache {

    private final Set<UUID> online = ConcurrentHashMap.newKeySet();
    private final Map<UUID, Long> balances = new ConcurrentHashMap<>();

    void join(UUID uuid) {
        online.add(uuid);
    }

    void quit(UUID uuid) {
        online.remove(uuid);
        balances.remove(uuid);
    }

    /** Stores a loaded balance; dropped if the player is no longer online. */
    void put(UUID uuid, long balance) {
        balances.compute(uuid, (id, old) -> online.contains(id) ? balance : null);
    }

    boolean contains(UUID uuid) {
        return balances.containsKey(uuid);
    }

    Long get(UUID uuid) {
        return balances.get(uuid);
    }

    void remove(UUID uuid) {
        balances.remove(uuid);
    }

    void clear() {
        online.clear();
        balances.clear();
    }
}
