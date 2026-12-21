package com.mcserver.discordbot.game.economy;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class BalanceCacheTest {

    private final BalanceCache cache = new BalanceCache();
    private final UUID id = UUID.randomUUID();

    @Test
    void aLoadThatFinishesAfterQuitIsDropped() {
        cache.join(id);
        cache.quit(id);
        cache.put(id, 500);
        assertNull(cache.get(id));
    }

    @Test
    void anOnlinePlayersBalanceIsKeptUntilCleared() {
        cache.join(id);
        cache.put(id, 500);
        assertEquals(500L, cache.get(id));
        cache.clear();
        cache.put(id, 500);
        assertNull(cache.get(id));
    }
}
