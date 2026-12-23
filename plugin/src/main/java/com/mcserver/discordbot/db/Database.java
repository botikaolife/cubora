package com.mcserver.discordbot.db;

import java.io.File;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * The plugin's single SQLite database ({@code plugins/Minecord/minecord.db}).
 *
 * One connection, every statement serialised through {@code synchronized}:
 * at this scale (chat XP, moderation logs, link codes) that is simpler and
 * safer than a pool. Callers on latency-sensitive threads - the Bukkit main
 * thread above all - must use {@link #async(Runnable)} for writes instead of
 * calling the store directly.
 *
 * The schema is created and upgraded on open via {@link Migrations}.
 */
public final class Database implements AutoCloseable {

    private final Connection connection;
    private final ExecutorService writer = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "Minecord-DB");
        thread.setDaemon(true);
        return thread;
    });

    private Database(String url, File file) {
        try {
            // Instantiated directly (not via DriverManager) so it works regardless of
            // which classloader the server's own copy of the driver lives in.
            Connection opened = new org.sqlite.JDBC().connect(url, new Properties());
            if (opened == null) throw new SQLException("SQLite driver rejected URL " + url);
            this.connection = opened;
            try (Statement st = connection.createStatement()) {
                st.execute("PRAGMA journal_mode = WAL");
                st.execute("PRAGMA synchronous = NORMAL");
                st.execute("PRAGMA foreign_keys = ON");
                st.execute("PRAGMA busy_timeout = 5000");
            }
            if (file != null) keepCopy(file);
            migrate();
        } catch (SQLException e) {
            throw new DatabaseException("Could not open the SQLite database", e);
        }
    }

    /** Opens (creating if needed) the database file, creating parent folders too. */
    public static Database open(File file) {
        File parent = file.getAbsoluteFile().getParentFile();
        if (parent != null && !parent.exists()) parent.mkdirs();
        return new Database("jdbc:sqlite:" + file.getAbsolutePath(), file.getAbsoluteFile());
    }

    /** A throwaway in-memory database, for tests. */
    public static Database openInMemory() {
        return new Database("jdbc:sqlite::memory:", null);
    }

    /** Writes a complete copy to a file that does not exist yet. */
    public synchronized void copyTo(File target) {
        update("VACUUM INTO ?", target.getAbsolutePath());
    }

    /** Before an existing database is upgraded, a copy is kept next to it: an older version can't read an upgraded one. */
    private void keepCopy(File file) {
        int version = schemaVersion();
        if (version == 0 || version >= Migrations.latestVersion()) return;
        String name = file.getName().replaceFirst("\\.db$", "");
        File copy = new File(file.getParentFile(), name + "-before-upgrade-v" + version + ".db");
        if (!copy.exists()) copyTo(copy);
    }

    public synchronized int schemaVersion() {
        Integer version = queryOne("PRAGMA user_version", row -> row.getInt(1));
        return version == null ? 0 : version;
    }

    private void migrate() throws SQLException {
        int current;
        try (Statement st = connection.createStatement(); ResultSet rs = st.executeQuery("PRAGMA user_version")) {
            current = rs.next() ? rs.getInt(1) : 0;
        }
        if (current > Migrations.latestVersion()) {
            throw new SQLException("Database schema v" + current + " is newer than this plugin supports (v"
                    + Migrations.latestVersion() + ") - was it created by a newer version?");
        }
        for (int version = current; version < Migrations.latestVersion(); version++) {
            connection.setAutoCommit(false);
            try (Statement st = connection.createStatement()) {
                for (String sql : Migrations.STEPS.get(version)) {
                    st.execute(sql);
                }
                // PRAGMA cannot take bind parameters; the value is a trusted int.
                st.execute("PRAGMA user_version = " + (version + 1));
                connection.commit();
            } catch (SQLException e) {
                connection.rollback();
                throw e;
            } finally {
                connection.setAutoCommit(true);
            }
        }
    }

    /** Runs INSERT/UPDATE/DELETE and returns the number of affected rows. */
    public synchronized int update(String sql, Object... params) {
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            bind(ps, params);
            return ps.executeUpdate();
        } catch (SQLException e) {
            throw new DatabaseException("SQL failed: " + sql, e);
        }
    }

    public synchronized <T> List<T> query(String sql, RowMapper<T> mapper, Object... params) {
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            bind(ps, params);
            try (ResultSet rs = ps.executeQuery()) {
                List<T> rows = new ArrayList<>();
                while (rs.next()) rows.add(mapper.map(rs));
                return rows;
            }
        } catch (SQLException e) {
            throw new DatabaseException("SQL failed: " + sql, e);
        }
    }

    /** First row, or null when the query matches nothing. */
    public synchronized <T> T queryOne(String sql, RowMapper<T> mapper, Object... params) {
        List<T> rows = query(sql, mapper, params);
        return rows.isEmpty() ? null : rows.get(0);
    }

    /** Runs several statements atomically; any exception rolls everything back. */
    public synchronized void transaction(Runnable work) {
        try {
            connection.setAutoCommit(false);
            boolean committed = false;
            try {
                work.run();
                connection.commit();
                committed = true;
            } finally {
                // Also covers a failed commit: turning auto-commit back on would otherwise commit the leftovers.
                try {
                    if (!committed) connection.rollback();
                } finally {
                    connection.setAutoCommit(true);
                }
            }
        } catch (SQLException e) {
            throw new DatabaseException("Transaction failed", e);
        }
    }

    /** Queues work on the database thread so the caller (e.g. the Bukkit main thread) never blocks on disk. */
    public void async(Runnable work) {
        try {
            writer.execute(() -> {
                try {
                    work.run();
                } catch (RuntimeException e) {
                    e.printStackTrace();
                }
            });
        } catch (java.util.concurrent.RejectedExecutionException ignored) {
            // Shutting down - the write is dropped, same as any in-flight work at stop.
        }
    }

    private static void bind(PreparedStatement ps, Object[] params) throws SQLException {
        for (int i = 0; i < params.length; i++) {
            Object value = params[i];
            if (value instanceof Boolean flag) value = flag ? 1 : 0;
            ps.setObject(i + 1, value);
        }
    }

    @Override
    public void close() {
        writer.shutdown();
        try {
            if (!writer.awaitTermination(5, TimeUnit.SECONDS)) writer.shutdownNow();
        } catch (InterruptedException e) {
            writer.shutdownNow();
            Thread.currentThread().interrupt();
        }
        synchronized (this) {
            try {
                connection.close();
            } catch (SQLException ignored) {
                // closing on shutdown; nothing useful to do
            }
        }
    }
}
