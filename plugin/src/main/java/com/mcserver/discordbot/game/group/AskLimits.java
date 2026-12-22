package com.mcserver.discordbot.game.group;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.LongSupplier;

/**
 * Keeps requests and invitations from being used to pester people: a player may only send so many in a while, an open
 * one cannot be sent again, and after a "no" the same group has to wait. Kept in memory. Main thread only.
 *
 * @param <G> what the request is from: a player, a party or a clan
 */
public final class AskLimits<G> {

    public enum Verdict { OK, ALREADY_OPEN, DECLINED_RECENTLY, TOO_MANY }

    private record Key<G>(UUID to, G from) { }

    private record Open(UUID sender, long until) { }

    private record Refused(UUID to, UUID sender) { }

    public static final int PER_SENDER = 5;
    public static final long WINDOW_MILLIS = 60_000;

    private final LongSupplier clock;
    private final long openMillis;
    private final long declinedMillis;
    private final Map<Key<G>, Open> open = new HashMap<>();
    private final Map<Key<G>, Long> declined = new HashMap<>();
    /** The player who was told no; otherwise they could start a new group and ask again at once. */
    private final Map<Refused, Long> refused = new HashMap<>();
    private final Map<UUID, Deque<Long>> sent = new HashMap<>();

    public AskLimits(long openMillis, long declinedMillis) {
        this(System::currentTimeMillis, openMillis, declinedMillis);
    }

    public AskLimits(LongSupplier clock, long openMillis, long declinedMillis) {
        this.clock = clock;
        this.openMillis = openMillis;
        this.declinedMillis = declinedMillis;
    }

    /** Opens an invitation from {@code from} to {@code to}, sent by the player {@code sender}. */
    public Verdict offer(UUID sender, UUID to, G from) {
        long now = clock.getAsLong();
        open.values().removeIf(o -> o.until() < now);
        declined.values().removeIf(until -> until < now);
        refused.values().removeIf(until -> until < now);
        sent.values().removeIf(times -> times.peekLast() < now - WINDOW_MILLIS);
        Key<G> key = new Key<>(to, from);
        if (declined.containsKey(key) || refused.containsKey(new Refused(to, sender))) return Verdict.DECLINED_RECENTLY;
        if (open.containsKey(key)) return Verdict.ALREADY_OPEN;
        Deque<Long> times = sent.computeIfAbsent(sender, k -> new ArrayDeque<>());
        while (!times.isEmpty() && times.peekFirst() < now - WINDOW_MILLIS) times.removeFirst();
        if (times.size() >= PER_SENDER) return Verdict.TOO_MANY;
        times.addLast(now);
        open.put(key, new Open(sender, now + openMillis));
        return Verdict.OK;
    }

    public boolean isOpen(UUID to, G from) {
        Open o = open.get(new Key<>(to, from));
        return o != null && o.until() >= clock.getAsLong();
    }

    /** Uses up an invitation; false when there is none or it expired. */
    public boolean take(UUID to, G from) {
        boolean ok = isOpen(to, from);
        open.remove(new Key<>(to, from));
        return ok;
    }

    /** Says no: neither the group nor the player who asked for it can ask again for a while. */
    public void decline(UUID to, G from) {
        long until = clock.getAsLong() + declinedMillis;
        Open was = open.remove(new Key<>(to, from));
        declined.put(new Key<>(to, from), until);
        if (was != null) refused.put(new Refused(to, was.sender()), until);
    }

    /** Everyone with an open invitation to {@code to}. */
    public Set<G> openFor(UUID to) {
        Set<G> out = new HashSet<>();
        for (Key<G> k : open.keySet()) if (k.to().equals(to) && isOpen(to, k.from())) out.add(k.from());
        return out;
    }

    public void clear() {
        open.clear();
        declined.clear();
        refused.clear();
        sent.clear();
    }

    /** What to tell the sender, or null for {@link Verdict#OK}. */
    public static String refusal(Verdict verdict, String name) {
        return switch (verdict) {
            case OK -> null;
            case ALREADY_OPEN -> name + " already has an open request from you.";
            case DECLINED_RECENTLY -> name + " said no recently. Try again later.";
            case TOO_MANY -> "You are sending too many requests. Wait a minute.";
        };
    }
}
