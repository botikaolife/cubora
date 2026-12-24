package com.mcserver.discordbot.game.ops;

import com.mcserver.discordbot.OldName;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.StringReader;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.DigestInputStream;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * Backups on disk: {@code <id>.zip} with what was copied, and {@code <id>.properties} that says when, by whom and what
 * the file must look like. Nothing about them is in the database, because the database is what gets replaced. Knows
 * nothing of the server; everything here is slow and must not run on the main thread.
 */
public final class BackupFiles {

    /** @param moved files that changed while they were copied, so their copy may be damaged */
    public record Info(String id, String kind, String by, String note, long at, int schema, String version, boolean worlds, long bytes, String sha256, int moved) {
        public boolean automatic() {
            return kind.equals(AUTO);
        }
    }

    /** What to copy of a world folder. */
    public record WorldFolder(String name, Path path) { }

    /** A reason a person can read. */
    public static final class BackupException extends Exception {
        public BackupException(String message) {
            super(message);
        }
    }

    public static final String AUTO = "auto";
    public static final String MANUAL = "manual";
    static final String DATABASE = "cubora.db";
    /** A place next to the data for what replaces it at the next start. */
    static final String RESTORE = "restore";
    static final String READY = "READY";
    static final String BEFORE = "before-restore-";
    /** Never copied: secrets, other copies, and the list of people whose data was deleted. */
    private static final Set<String> SKIP = Set.of("backups", RESTORE, "exports", "datamove", AddressMarks.KEY_FILE, Erasures.FILE, DATABASE, DATABASE + "-wal", DATABASE + "-shm", DATABASE + "-journal");
    private static final Pattern ID = Pattern.compile("\\d{8}-\\d{6}");
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");
    private static final Pattern TOKEN = Pattern.compile("(?m)^token[ \\t]*:.*$");
    private static final int COPY_TRIES = 3;

    private final Path data;
    private final Path dir;

    public BackupFiles(Path data, Path dir) {
        this.data = data;
        this.dir = dir;
    }

    public Path dir() {
        return dir;
    }

    static String stamp(long at) {
        return STAMP.format(LocalDateTime.ofInstant(Instant.ofEpochSecond(at), ZoneId.systemDefault()));
    }

    /** Newest first. Files that are not ours are left alone. */
    public List<Info> list() {
        List<Info> out = new ArrayList<>();
        if (!Files.isDirectory(dir)) return out;
        try (DirectoryStream<Path> files = Files.newDirectoryStream(dir, "*.properties")) {
            for (Path f : files) {
                Info i = read(f);
                if (i != null && Files.isRegularFile(zip(i.id()))) out.add(i);
            }
        } catch (IOException e) {
            return out;
        }
        out.sort(Comparator.comparing(Info::id).reversed());
        return out;
    }

    public Info find(String id) {
        return id != null && ID.matcher(id).matches() ? list().stream().filter(i -> i.id().equals(id)).findFirst().orElse(null) : null;
    }

    private Path zip(String id) {
        return dir.resolve(id + ".zip");
    }

    // ---- making one

    /**
     * Copies the data, and the worlds when given, and checks the result. Only a copy that passed gets its final name.
     *
     * @param minFree bytes that must stay free
     */
    public Info create(String kind, String by, String note, String version, List<WorldFolder> worlds, long minFree, long now, BooleanSupplier cancelled) throws IOException, BackupException {
        Files.createDirectories(dir);
        cleanUp();
        long named = now;
        while (Files.exists(zip(stamp(named)))) named++; // two in the same second
        String id = stamp(named);
        long needed = size(data, true);
        for (WorldFolder w : worlds) needed += size(w.path(), false);
        long free = dir.toFile().getUsableSpace();
        // Twice the database: once in the file and once on the side while it is copied.
        needed += Files.exists(data.resolve(DATABASE)) ? Files.size(data.resolve(DATABASE)) * 2 : 0;
        if (free > 0 && free - needed < minFree) throw new BackupException("there is not enough space: it may need " + mb(needed) + " MB and " + mb(free) + " MB are free");
        Path part = dir.resolve(id + ".zip.part");
        Path db = dir.resolve(id + ".db.part");
        Path one = dir.resolve(id + ".file.part");
        try {
            copyDatabase(data.resolve(DATABASE), db);
            int schema = checkDatabase(db);
            MessageDigest sha = sha();
            int[] moved = {0};
            try (ZipOutputStream out = new ZipOutputStream(new DigestOutputStream(new BufferedOutputStream(Files.newOutputStream(part)), sha), StandardCharsets.UTF_8)) {
                out.setLevel(Deflater.BEST_SPEED);
                put(out, "data/" + DATABASE, db);
                walk(data, true, (name, file) -> {
                    if (cancelled.getAsBoolean()) throw new IOException("the server is stopping");
                    if (name.equals("config.yml")) put(out, "data/" + name, withoutToken(Files.readString(file)).getBytes(StandardCharsets.UTF_8));
                    else copy(out, "data/" + name, file, one, moved);
                });
                for (WorldFolder w : worlds) {
                    // The second round finds what was just being replaced in the first: the server writes files like
                    // level.dat by moving a new one over the old one.
                    Set<String> have = new HashSet<>();
                    for (int round = 0; round < 2; round++) {
                        walk(w.path(), false, (name, file) -> {
                            if (cancelled.getAsBoolean()) throw new IOException("the server is stopping");
                            if (!have.contains(name) && copy(out, "worlds/" + w.name() + "/" + name, file, one, moved)) have.add(name);
                        });
                    }
                    if (Files.exists(w.path().resolve("level.dat")) && !have.contains("level.dat")) throw new BackupException("level.dat of " + w.name() + " could not be read");
                }
            }
            Info info = new Info(id, kind, by, note, now, schema, version, !worlds.isEmpty(), Files.size(part), HexFormat.of().formatHex(sha.digest()), moved[0]);
            String problem = check(info, part);
            if (problem != null) throw new BackupException("the new backup did not pass the check: " + problem);
            Files.move(part, zip(id));
            write(info);
            return info;
        } finally {
            Files.deleteIfExists(part);
            Files.deleteIfExists(db);
            Files.deleteIfExists(one);
        }
    }

    private static long mb(long bytes) {
        return bytes / (1024 * 1024);
    }

    /** Removes halves that a crash left behind. */
    private void cleanUp() throws IOException {
        try (DirectoryStream<Path> files = Files.newDirectoryStream(dir, "*.part")) {
            for (Path f : files) if (f.getFileName().toString().matches("\\d{8}-\\d{6}\\..*part")) Files.deleteIfExists(f);
        }
    }

    /** A second connection reads the database, so the server can go on writing meanwhile and the copy is still from one moment. */
    private static void copyDatabase(Path from, Path to) throws BackupException {
        try (Connection c = connect(from); PreparedStatement ps = c.prepareStatement("VACUUM INTO ?")) {
            ps.setString(1, to.toAbsolutePath().toString());
            ps.execute();
        } catch (SQLException e) {
            throw new BackupException("the database could not be copied: " + e.getMessage());
        }
    }

    private static Connection connect(Path db) throws SQLException {
        Properties p = new Properties();
        p.setProperty("busy_timeout", "10000");
        Connection c = new org.sqlite.JDBC().connect("jdbc:sqlite:" + db.toAbsolutePath(), p);
        if (c == null) throw new SQLException("no SQLite");
        return c;
    }

    /** The schema version of a sound database. */
    private static int checkDatabase(Path db) throws BackupException {
        try (Connection c = connect(db); Statement st = c.createStatement()) {
            try (ResultSet r = st.executeQuery("PRAGMA integrity_check")) {
                String said = r.next() ? r.getString(1) : "nothing";
                if (!"ok".equalsIgnoreCase(said)) throw new BackupException("the database in it is damaged: " + said);
            }
            try (ResultSet r = st.executeQuery("PRAGMA user_version")) {
                return r.next() ? r.getInt(1) : 0;
            }
        } catch (SQLException e) {
            throw new BackupException("the database in it can't be opened: " + e.getMessage());
        }
    }

    private interface Each {
        void file(String name, Path file) throws IOException;
    }

    /** Every normal file below, with / in its name. Links are not followed, so a backup never leaves the folder. */
    private void walk(Path root, boolean own, Each each) throws IOException {
        Path backups = dir.toAbsolutePath().normalize();
        Files.walkFileTree(root, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path d, BasicFileAttributes a) {
                if (d.toAbsolutePath().normalize().equals(backups)) return FileVisitResult.SKIP_SUBTREE;
                return own && d.getParent().equals(root) && skipped(d.getFileName().toString()) ? FileVisitResult.SKIP_SUBTREE : FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path f, BasicFileAttributes a) throws IOException {
                String name = f.getFileName().toString();
                if (!a.isRegularFile() || name.equals("session.lock") || name.endsWith(".part") || own && f.getParent().equals(root) && skipped(name)) return FileVisitResult.CONTINUE;
                each.file(root.relativize(f).toString().replace(File.separatorChar, '/'), f);
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFileFailed(Path f, IOException e) throws IOException {
                if (e instanceof NoSuchFileException) return FileVisitResult.CONTINUE; // the server just removed it
                throw e;
            }
        });
    }

    private static boolean skipped(String name) {
        return SKIP.contains(name) || name.startsWith(BEFORE) || name.startsWith("cubora-before-upgrade-");
    }

    private long size(Path root, boolean own) throws IOException {
        long[] sum = {0};
        walk(root, own, (name, file) -> {
            try {
                sum[0] += Files.size(file);
            } catch (NoSuchFileException e) {
                // gone since
            }
        });
        return sum[0];
    }

    /** False when the file is gone. Copies aside first, and again when the file changed meanwhile, because the server may be writing a region. */
    private static boolean copy(ZipOutputStream out, String name, Path file, Path aside, int[] moved) throws IOException {
        boolean still = false;
        for (int i = 0; i < COPY_TRIES && !still; i++) {
            try {
                BasicFileAttributes before = Files.readAttributes(file, BasicFileAttributes.class);
                Files.copy(file, aside, StandardCopyOption.REPLACE_EXISTING);
                BasicFileAttributes after = Files.readAttributes(file, BasicFileAttributes.class);
                still = before.size() == after.size() && before.lastModifiedTime().equals(after.lastModifiedTime());
            } catch (NoSuchFileException e) {
                return false; // removed by the server
            }
        }
        if (!still) moved[0]++;
        put(out, name, aside);
        return true;
    }

    private static void put(ZipOutputStream out, String name, Path file) throws IOException {
        out.putNextEntry(new ZipEntry(name));
        Files.copy(file, out);
        out.closeEntry();
    }

    private static void put(ZipOutputStream out, String name, byte[] bytes) throws IOException {
        out.putNextEntry(new ZipEntry(name));
        out.write(bytes);
        out.closeEntry();
    }

    // ---- the token of the bot

    /** The config without the bot token: whoever gets hold of a backup must not get the bot too. */
    static String withoutToken(String yaml) {
        return TOKEN.matcher(yaml).replaceAll("token: \"\"");
    }

    /** {@code yaml} with the token line of {@code current}. */
    static String withTokenOf(String yaml, String current) {
        Matcher now = TOKEN.matcher(current);
        if (!now.find()) return yaml;
        String line = now.group();
        Matcher old = TOKEN.matcher(yaml);
        return old.find() ? old.replaceFirst(Matcher.quoteReplacement(line)) : line + "\n" + yaml;
    }

    // ---- checking

    /** Null when the backup is what it was when it was made, otherwise what is wrong. */
    public String verify(String id) throws IOException {
        Info i = find(id);
        return i == null ? "there is no such backup" : check(i, zip(id));
    }

    private String check(Info info, Path zip) throws IOException {
        if (Files.size(zip) != info.bytes()) return "the file has a different size than when it was made";
        MessageDigest sha = sha();
        try (InputStream in = new DigestInputStream(Files.newInputStream(zip), sha)) {
            in.transferTo(OutputStream.nullOutputStream());
        }
        if (!HexFormat.of().formatHex(sha.digest()).equals(info.sha256())) return "the file was changed or damaged";
        Path db = dir.resolve(info.id() + ".check.part");
        try {
            boolean found = false;
            try (ZipInputStream in = open(zip)) {
                for (ZipEntry e = in.getNextEntry(); e != null; e = in.getNextEntry()) {
                    if (e.getName().equals("data/" + DATABASE) || e.getName().equals("data/" + OldName.DATABASE)) {
                        Files.copy(in, db, StandardCopyOption.REPLACE_EXISTING);
                        found = true;
                    } else {
                        in.transferTo(OutputStream.nullOutputStream()); // reading to the end checks each file
                    }
                }
            }
            if (!found) return "there is no database in it";
            checkDatabase(db);
            return null;
        } catch (BackupException | java.util.zip.ZipException e) {
            return e.getMessage();
        } finally {
            Files.deleteIfExists(db);
        }
    }

    private static ZipInputStream open(Path zip) throws IOException {
        return new ZipInputStream(new BufferedInputStream(Files.newInputStream(zip)), StandardCharsets.UTF_8);
    }

    private static MessageDigest sha() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    // ---- removing

    public boolean delete(String id) throws IOException {
        if (find(id) == null) return false;
        Files.deleteIfExists(zip(id));
        Files.deleteIfExists(dir.resolve(id + ".properties"));
        return true;
    }

    /** Removes the oldest automatic backups; those made by hand stay until someone deletes them. */
    public List<String> prune(int keep) throws IOException {
        List<String> gone = new ArrayList<>();
        List<Info> auto = list().stream().filter(Info::automatic).toList();
        for (Info i : auto.subList(Math.min(keep, auto.size()), auto.size())) if (delete(i.id())) gone.add(i.id());
        return gone;
    }

    // ---- getting something back

    /** Puts the data of a backup next to the current data. It takes its place at the next start, see {@link RestoreStep}. */
    public void prepareRestore(String id, String by, int newestSchema, long now) throws IOException, BackupException {
        Info i = find(id);
        if (i == null) throw new BackupException("there is no such backup");
        if (i.schema() > newestSchema) throw new BackupException("it was made by a newer version of Cubora");
        String problem = check(i, zip(id));
        if (problem != null) throw new BackupException(problem);
        cancelRestore();
        Path to = data.resolve(RESTORE);
        extract(id, "data/", to);
        OldName.files(to);
        Properties p = new Properties();
        p.setProperty("id", id);
        p.setProperty("by", by);
        p.setProperty("made", String.valueOf(i.at()));
        p.setProperty("asked", String.valueOf(now));
        store(p, to.resolve(READY)); // last: without it nothing happens
    }

    /** The backup that is put back at the next start, or null. */
    public String pendingRestore() {
        Properties p = load(data.resolve(RESTORE).resolve(READY));
        return p == null ? null : p.getProperty("id");
    }

    public boolean cancelRestore() throws IOException {
        Path to = data.resolve(RESTORE);
        boolean was = Files.deleteIfExists(to.resolve(READY));
        deleteTree(to);
        return was;
    }

    /** Unpacks the worlds of a backup into a folder of their own, for someone to put in place by hand. */
    public Path unpackWorlds(String id, long minFree) throws IOException, BackupException {
        Info i = find(id);
        if (i == null) throw new BackupException("there is no such backup");
        if (!i.worlds()) throw new BackupException("there are no worlds in it");
        String problem = check(i, zip(id));
        if (problem != null) throw new BackupException(problem);
        long needed = 0;
        try (java.util.zip.ZipFile z = new java.util.zip.ZipFile(zip(id).toFile())) {
            for (var all = z.entries(); all.hasMoreElements();) needed += Math.max(0, all.nextElement().getSize());
        }
        long free = dir.toFile().getUsableSpace();
        if (free > 0 && free - needed < minFree) throw new BackupException("there is not enough space: it needs " + mb(needed) + " MB and " + mb(free) + " MB are free");
        Path to = dir.resolve("unpacked-" + id);
        if (Files.exists(to)) throw new BackupException("it is already unpacked in " + to + ". Remove that folder first");
        extract(id, "worlds/", to);
        return to;
    }

    private void extract(String id, String prefix, Path to) throws IOException, BackupException {
        Path root = to.toAbsolutePath().normalize();
        Files.createDirectories(root);
        try (ZipInputStream in = open(zip(id))) {
            for (ZipEntry e = in.getNextEntry(); e != null; e = in.getNextEntry()) {
                if (!e.getName().startsWith(prefix) || e.isDirectory()) continue;
                Path file = root.resolve(e.getName().substring(prefix.length())).normalize();
                if (!file.startsWith(root) || file.equals(root)) throw new BackupException("it contains a file with a wrong name");
                Files.createDirectories(file.getParent());
                Files.copy(in, file, StandardCopyOption.REPLACE_EXISTING);
            }
        }
    }

    static void deleteTree(Path root) throws IOException {
        if (!Files.exists(root, LinkOption.NOFOLLOW_LINKS)) return;
        Files.walkFileTree(root, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult visitFile(Path f, BasicFileAttributes a) throws IOException {
                Files.delete(f);
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult postVisitDirectory(Path d, IOException e) throws IOException {
                if (e != null) throw e;
                Files.delete(d);
                return FileVisitResult.CONTINUE;
            }
        });
    }

    // ---- the description

    private void write(Info i) throws IOException {
        Properties p = new Properties();
        p.setProperty("kind", i.kind());
        p.setProperty("by", i.by());
        p.setProperty("note", i.note());
        p.setProperty("at", String.valueOf(i.at()));
        p.setProperty("schema", String.valueOf(i.schema()));
        p.setProperty("version", i.version());
        p.setProperty("worlds", String.valueOf(i.worlds()));
        p.setProperty("bytes", String.valueOf(i.bytes()));
        p.setProperty("sha256", i.sha256());
        p.setProperty("moved", String.valueOf(i.moved()));
        store(p, dir.resolve(i.id() + ".properties"));
    }

    private static Info read(Path f) {
        String id = f.getFileName().toString().replace(".properties", "");
        Properties p = ID.matcher(id).matches() ? load(f) : null;
        if (p == null) return null;
        try {
            return new Info(id, p.getProperty("kind", MANUAL).toLowerCase(Locale.ROOT), p.getProperty("by", "?"), p.getProperty("note", ""), Long.parseLong(p.getProperty("at", "0")),
                    Integer.parseInt(p.getProperty("schema", "0")), p.getProperty("version", "?"), Boolean.parseBoolean(p.getProperty("worlds")), Long.parseLong(p.getProperty("bytes", "0")),
                    p.getProperty("sha256", ""), Integer.parseInt(p.getProperty("moved", "0")));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    static Properties load(Path f) {
        if (!Files.isRegularFile(f)) return null;
        Properties p = new Properties();
        try {
            p.load(new StringReader(Files.readString(f)));
            return p;
        } catch (IOException | IllegalArgumentException e) {
            return null;
        }
    }

    private static void store(Properties p, Path f) throws IOException {
        StringWriter w = new StringWriter();
        p.store(w, "Cubora backup");
        Path part = f.resolveSibling(f.getFileName() + ".part");
        Files.writeString(part, w.toString());
        Files.move(part, f, StandardCopyOption.REPLACE_EXISTING);
    }
}
