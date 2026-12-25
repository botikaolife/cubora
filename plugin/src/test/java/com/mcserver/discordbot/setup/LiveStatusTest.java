package com.mcserver.discordbot.setup;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LiveStatusTest {

    @Test
    void aNewNumberAlwaysLeavesOneRenameForOffline() {
        long now = 10_000_000;
        List<Long> one = List.of(now - TimeUnit.MINUTES.toMillis(1));
        List<Long> two = List.of(one.get(0), one.get(0));
        assertTrue(ServerCounter.mayRename(List.of(), now, false));
        assertFalse(ServerCounter.mayRename(one, now, false));
        assertTrue(ServerCounter.mayRename(one, now, true));
        assertFalse(ServerCounter.mayRename(two, now, true));
        assertTrue(ServerCounter.mayRename(two, now + TimeUnit.MINUTES.toMillis(10), false));
    }

    @Test
    void theMessageSaysOnlineOrOffline() {
        String on = ServerCounter.status(new ServerCounter.Now(2, 20, "1.20.4"), 100);
        assertTrue(on.contains("Online") && on.contains("2 of 20") && on.contains("<t:100:R>"), on);
        assertTrue(ServerCounter.status(null, 100).contains("Offline"));
    }
}
