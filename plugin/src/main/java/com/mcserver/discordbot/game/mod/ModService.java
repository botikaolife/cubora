package com.mcserver.discordbot.game.mod;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/**
 * Mutes, warnings and freezes, with no Bukkit types. Writes and {@link #load} block on the database: call them from
 * an async task. {@link #activeMute}, {@link #isFrozen} and the other readers only look at memory and are safe from
 * any thread, including the chat event and the main thread.
 *
 * <p>Each online player has a small cached standing (their mutes that were still in force when loaded, and their
 * count of warnings). Expiry needs no timer: {@link PunishRules#activeMute} compares the stored end with the clock on
 * every read, so a mute that ends is simply not returned any more.
 *
 * <p>A player who is not loaded reads as not muted. The caller loads on login ({@code AsyncPlayerPreLoginEvent}, which
 * may block) so the cache is filled before the player can chat.
 *
 * <p>A freeze lives in memory only. It survives the player leaving and rejoining (otherwise logging out would end it)
 * and ends with {@link #unfreeze}, {@link #shutdown} or a server restart.
 */
public final class ModService {

    /** One side of a punishment. {@code uuid} is null for the console. */
    public record Who(UUID uuid, String name) {
        public static final String CONSOLE_NAME = "console";

        public Who {
            if (name == null || name.isBlank()) throw new IllegalArgumentException("name is missing");
        }

        public static Who console() {
            return new Who(null, CONSOLE_NAME);
        }

        public static Who player(UUID uuid, String name) {
            if (uuid == null) throw new IllegalArgumentException("uuid is missing");
            return new Who(uuid, name);
        }
    }

    /**
     * Result of issuing a punishment. When {@code denial} is not NONE nothing was stored and {@code punishment} is
     * null. {@code activeWarnings} is the target's count after a warning, 0 for a mute.
     */
    public record Issue(Punishment punishment, PunishRules.Denial denial, int activeWarnings) {
        public boolean ok() {
            return denial == PunishRules.Denial.NONE;
        }
    }

    /**
     * Result of {@link #freeze(Who, Who, boolean)}. When {@code denial} is not NONE nothing changed. {@code changed} is
     * false when the player was already frozen (so a second /freeze says so instead of announcing again).
     */
    public record Freeze(PunishRules.Denial denial, boolean changed) {
        public boolean ok() {
            return denial == PunishRules.Denial.NONE;
        }
    }

    /** What the cache keeps for one player. */
    private record Standing(List<Punishment> mutes, int warnings) { }

    private final ModStore store;
    private final LongSupplier clock;
    private final Object lock = new Object();
    private final Map<UUID, Standing> cache = new ConcurrentHashMap<>();
    private final Set<UUID> frozen = ConcurrentHashMap.newKeySet();

    public ModService(ModStore store) {
        this(store, () -> Instant.now().getEpochSecond());
    }

    /** @param clock epoch seconds; a parameter so tests can move time. */
    public ModService(ModStore store, LongSupplier clock) {
        this.store = store;
        this.clock = clock;
    }

    // ---- cache ---------------------------------------------------------------------------------------------------

    /** Reads the player's standing from the database into memory. Blocking. */
    public void load(UUID player) {
        synchronized (lock) {
            cache.put(player, read(player));
        }
    }

    public void unload(UUID player) {
        cache.remove(player);
    }

    public boolean loaded(UUID player) {
        return cache.containsKey(player);
    }

    /** The mute that counts for the player right now (memory only), or empty when not muted or not loaded. */
    public Optional<Punishment> activeMute(UUID player) {
        Standing s = cache.get(player);
        return s == null ? Optional.empty() : PunishRules.activeMute(s.mutes(), clock.getAsLong());
    }

    /** Active warnings of a loaded player (memory only), 0 when not loaded. */
    public int cachedWarnings(UUID player) {
        Standing s = cache.get(player);
        return s == null ? 0 : s.warnings();
    }

    /** Lines shown to a player who just joined (memory only): their mute and warning count, empty when clean. */
    public List<String> joinNotice(UUID player) {
        Standing s = cache.get(player);
        if (s == null) return List.of();
        long now = clock.getAsLong();
        return ModView.joinNotice(PunishRules.activeMute(s.mutes(), now), s.warnings(), now);
    }

    private Standing read(UUID player) {
        return new Standing(List.copyOf(store.liveMutes(player, clock.getAsLong())), store.activeWarnings(player));
    }

    private void refresh(UUID player) {
        if (cache.containsKey(player)) cache.put(player, read(player));
    }

    // ---- punishing -----------------------------------------------------------------------------------------------

    /**
     * Mutes a player. {@code lengthSeconds} is {@link PunishRules#PERMANENT} or between the minimum and maximum
     * length. {@code targetExempt} is true when the target holds the exempt permission (the caller knows, this class
     * has no permissions).
     *
     * @throws IllegalArgumentException when the length is out of range or the reason is not valid (the command layer
     *                                  uses {@link PunishRules} first, so a player sees the message, not the exception)
     */
    public Issue mute(Who target, Who actor, boolean targetExempt, long lengthSeconds, String reason) {
        if (lengthSeconds != PunishRules.PERMANENT
                && (lengthSeconds < PunishRules.MIN_MUTE_SECONDS || lengthSeconds > PunishRules.MAX_MUTE_SECONDS)) {
            throw new IllegalArgumentException("Mute length out of range: " + lengthSeconds);
        }
        String cleaned = cleanReason(reason);
        PunishRules.Denial denial = deny(target, actor, targetExempt);
        if (denial != PunishRules.Denial.NONE) return new Issue(null, denial, 0);
        synchronized (lock) {
            long now = clock.getAsLong();
            Punishment stored = store.add(new Punishment(0, target.uuid(), target.name(), actor.uuid(), actor.name(),
                    PunishKind.MUTE, cleaned, now, PunishRules.expiresAt(now, lengthSeconds), null, null));
            refresh(target.uuid());
            return new Issue(stored, PunishRules.Denial.NONE, 0);
        }
    }

    /** Warns a player. Same refusals and exceptions as {@link #mute}. */
    public Issue warn(Who target, Who actor, boolean targetExempt, String reason) {
        String cleaned = cleanReason(reason);
        PunishRules.Denial denial = deny(target, actor, targetExempt);
        if (denial != PunishRules.Denial.NONE) return new Issue(null, denial, 0);
        synchronized (lock) {
            Punishment stored = store.add(new Punishment(0, target.uuid(), target.name(), actor.uuid(), actor.name(),
                    PunishKind.WARN, cleaned, clock.getAsLong(), null, null, null));
            refresh(target.uuid());
            return new Issue(stored, PunishRules.Denial.NONE, store.activeWarnings(target.uuid()));
        }
    }

    /** Lifts every mute still in force for the player. Returns what was lifted (empty when they were not muted). */
    public List<Punishment> unmute(UUID target, String by) {
        synchronized (lock) {
            List<Punishment> lifted = store.revokeLiveMutes(target, clock.getAsLong(), requireName(by));
            refresh(target);
            return lifted;
        }
    }

    /**
     * Lifts one mute or warning by its history number. Empty when the number does not exist or was already lifted
     * (an ended mute can still be revoked, which only changes its history row).
     */
    public Optional<Punishment> revoke(long id, String by) {
        synchronized (lock) {
            long now = clock.getAsLong();
            if (!store.revoke(id, now, requireName(by))) return Optional.empty();
            Punishment lifted = store.get(id);
            if (lifted != null) refresh(lifted.target());
            return Optional.ofNullable(lifted);
        }
    }

    /** Everything on record for a player, oldest first. Blocking. */
    public List<Punishment> history(UUID target) {
        return store.history(target);
    }

    private static PunishRules.Denial deny(Who target, Who actor, boolean targetExempt) {
        if (target.uuid() == null) throw new IllegalArgumentException("a punishment needs a player as target");
        return PunishRules.deny(actor.uuid() != null && actor.uuid().equals(target.uuid()), targetExempt);
    }

    private static String cleanReason(String reason) {
        PunishRules.Reason r = PunishRules.cleanReason(reason);
        if (!r.ok()) throw new IllegalArgumentException(r.error());
        return r.text();
    }

    private static String requireName(String by) {
        if (by == null || by.isBlank()) throw new IllegalArgumentException("who lifted it is missing");
        return by;
    }

    // ---- freeze (memory only) ------------------------------------------------------------------------------------

    /**
     * Freezes a player for a staff member: same refusals as {@link #mute} (yourself, an exempt player), nothing is
     * stored. The caller knows whether the target holds the exempt permission, this class has no permissions.
     */
    public Freeze freeze(Who target, Who actor, boolean targetExempt) {
        PunishRules.Denial denial = deny(target, actor, targetExempt);
        if (denial != PunishRules.Denial.NONE) return new Freeze(denial, false);
        return new Freeze(PunishRules.Denial.NONE, frozen.add(target.uuid()));
    }

    /** True when the player was not frozen before. */
    public boolean freeze(UUID player) {
        return frozen.add(player);
    }

    /** True when the player was frozen. */
    public boolean unfreeze(UUID player) {
        return frozen.remove(player);
    }

    public boolean isFrozen(UUID player) {
        return frozen.contains(player);
    }

    public Set<UUID> frozenPlayers() {
        return Set.copyOf(frozen);
    }

    /** Forgets every cached standing and releases every frozen player. Stored punishments are untouched. */
    public void shutdown() {
        cache.clear();
        frozen.clear();
    }
}
