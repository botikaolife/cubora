package com.mcserver.discordbot.game.log;

import java.time.Instant;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.LongSupplier;

/**
 * Records and reads the activity log, with no Bukkit types. Every method that touches the database blocks: call it
 * from the database thread or an async task. {@link #settings} and {@link #enabled} only read memory.
 *
 * <p>A {@code record*} method does nothing (returns empty) when the kind is not switched on, so a listener can call
 * it for every event and let the service decide. A database failure is thrown ({@code DatabaseException}), not
 * swallowed: the caller logs it, because a log that silently stops writing is worse than a noisy one.
 *
 * <p>The settings are replaced as a whole, so a reader never sees half of a reload. Until {@link #configure} is
 * called the defaults apply (join, quit, death; the default private commands; 30 days).
 */
public final class LogService {

    /** Where an event happened. Block coordinates. */
    public record Place(String world, int x, int y, int z) {
        public Place {
            if (world == null || world.isBlank()) throw new IllegalArgumentException("world is missing");
        }
    }

    /** What is read from the config: which kinds, which commands keep no arguments, how long rows stay. */
    public record Settings(Set<LogKind> kinds, List<String> privateCommands, int retentionDays) {
        public Settings {
            kinds = Set.copyOf(kinds);
            privateCommands = List.copyOf(privateCommands);
        }

        public static Settings defaults() {
            return new Settings(LogRules.defaultKinds(), LogRules.DEFAULT_PRIVATE_COMMANDS, LogRules.DEFAULT_RETENTION_DAYS);
        }
    }

    /** A player's newest rows and how many rows they have in all, so the view can say "... and N more". */
    public record History(List<LogEntry> newest, long total) { }

    private final LogStore store;
    private final LongSupplier clock;
    private volatile Settings settings = Settings.defaults();

    public LogService(LogStore store) {
        this(store, () -> Instant.now().getEpochSecond());
    }

    public LogService(LogStore store, LongSupplier clock) {
        this.store = store;
        this.clock = clock;
    }

    /**
     * Applies the config. {@code kindWords} null means the defaults, an empty list means nothing is logged (kept, not
     * replaced by defaults); {@code privateCommands} null means {@link LogRules#DEFAULT_PRIVATE_COMMANDS}, an empty
     * list means every command keeps its arguments; {@code retentionDays} is clamped by {@link LogRules#retentionDays}.
     * Returns the words that were not a kind so the console can name them.
     */
    public List<String> configure(Collection<String> kindWords, Collection<String> privateCommands, long retentionDays) {
        LogRules.Kinds kinds = LogRules.parseKinds(kindWords);
        List<String> priv = privateCommands == null ? LogRules.DEFAULT_PRIVATE_COMMANDS : List.copyOf(privateCommands);
        this.settings = new Settings(kinds.kinds(), priv, LogRules.retentionDays(retentionDays));
        return kinds.unknown();
    }

    public Settings settings() {
        return settings;
    }

    public boolean enabled(LogKind kind) {
        return LogRules.shouldRecord(kind, settings.kinds());
    }

    public Optional<LogEntry> recordJoin(UUID player, String name, Place place) {
        return write(LogKind.JOIN, player, name, "", place);
    }

    public Optional<LogEntry> recordQuit(UUID player, String name, Place place) {
        return write(LogKind.QUIT, player, name, "", place);
    }

    /** {@code message} is the plain text of the death message, null or blank when the server gave none. */
    public Optional<LogEntry> recordDeath(UUID player, String name, String message, Place place) {
        if (!enabled(LogKind.DEATH)) return Optional.empty();
        return write(LogKind.DEATH, player, name, LogRules.deathDetail(message), place);
    }

    /**
     * {@code line} is what the player typed. Nothing is written when commands are not logged or the line holds no
     * command name; a private command is stored without its arguments.
     */
    public Optional<LogEntry> recordCommand(UUID player, String name, String line, Place place) {
        if (!enabled(LogKind.COMMAND)) return Optional.empty();
        String detail = LogRules.commandDetail(line, settings.privateCommands());
        if (detail.isEmpty()) return Optional.empty();
        return write(LogKind.COMMAND, player, name, detail, place);
    }

    private Optional<LogEntry> write(LogKind kind, UUID player, String name, String detail, Place place) {
        if (!enabled(kind)) return Optional.empty();
        LogEntry entry = new LogEntry(0, kind, player, name, detail,
                place == null ? null : place.world(), place == null ? 0 : place.x(),
                place == null ? 0 : place.y(), place == null ? 0 : place.z(), Math.max(0, clock.getAsLong()));
        return Optional.of(store.add(entry));
    }

    /** The newest {@link LogView#ROWS} rows of a player and the total they have. */
    public History history(UUID player) {
        return new History(store.history(player, LogView.ROWS), store.count(player));
    }

    /** Removes rows older than the retention age. Returns how many were removed. Run it on start and now and then. */
    public int prune() {
        return store.prune(LogRules.cutoff(clock.getAsLong(), settings.retentionDays()));
    }
}
