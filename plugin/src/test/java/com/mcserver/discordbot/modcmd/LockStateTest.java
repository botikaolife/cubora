package com.mcserver.discordbot.modcmd;

import static org.junit.jupiter.api.Assertions.*;
import com.mcserver.discordbot.support.SettingsAccess;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class LockStateTest {
    private static final String A = "123456789012345678", B = "987654321098765432", C = "111111111111111111";

    @Test void lockDecisions() {
        assertEquals(LockState.Lock.LOCK, LockState.lock(false, false));
        assertEquals(LockState.Lock.LOCK, LockState.lock(false, true));
        assertEquals(LockState.Lock.ALREADY_LOCKED, LockState.lock(true, true));
        assertEquals(LockState.Lock.READ_ONLY, LockState.lock(true, false));
    }
    @Test void aReadOnlyChannelIsNeverUnlocked() {
        assertEquals(LockState.Unlock.NOT_MINE, LockState.unlock(true, false));
        assertEquals(LockState.Unlock.NOT_MINE, LockState.unlock(false, false));
    }
    @Test void myChannelUnlocksOnlyWhileStillDenied() {
        assertEquals(LockState.Unlock.UNLOCK, LockState.unlock(true, true));
        assertEquals(LockState.Unlock.NOT_LOCKED, LockState.unlock(false, true));
    }
    @Test void decodeIsStrict() {
        assertEquals(List.of(A, B), LockState.decode(" " + A + ", junk ,12,," + B + "," + A));
        assertEquals(List.of(), LockState.decode(null));
        assertEquals(List.of(), LockState.decode(""));
    }
    @Test void decodeIsBounded() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 600; i++) sb.append(100000000000000000L + i).append(',');
        assertEquals(LockState.MAX, LockState.decode(sb.toString()).size());
    }
    @Test void addAndRemoveRoundTrip() {
        String s = LockState.add(null, List.of(A, B));
        s = LockState.add(s, List.of(B, C));
        assertEquals(List.of(A, B, C), LockState.decode(s));
        assertEquals(List.of(A, C), LockState.decode(LockState.remove(s, List.of(B))));
        assertEquals("", LockState.remove(s, List.of(A, B, C)));
    }
    @Test void encodeDropsNonIds() {
        assertEquals(A, LockState.encode(List.of(A, "x", "12")));
    }

    private static final class MemSettings implements SettingsAccess {
        final Map<String, String> m = new HashMap<>();
        public String get(String g, String k) { return m.get(g + "|" + k); }
        public void set(String g, String k, String v) { m.put(g + "|" + k, v); }
        public void remove(String g, String k) { m.remove(g + "|" + k); }
    }

    @Test void registryIsPerServerAndRemovesTheKeyWhenEmpty() {
        MemSettings s = new MemSettings();
        LockRegistry r = new LockRegistry(s);
        r.track("g1", List.of(A, B));
        r.track("g2", List.of(C));
        assertEquals(List.of(A, B), r.mine("g1"));
        assertTrue(r.isMine("g2", C));
        assertFalse(r.isMine("g1", C));
        r.untrack("g1", List.of(A, B));
        assertEquals(List.of(), r.mine("g1"));
        assertNull(s.get("g1", LockState.KEY));
        assertEquals(List.of(C), r.mine("g2"));
    }
    @Test void trackingNothingWritesNothing() {
        MemSettings s = new MemSettings();
        new LockRegistry(s).track("g", List.of());
        new LockRegistry(s).untrack("g", List.of());
        assertTrue(s.m.isEmpty());
    }
}
