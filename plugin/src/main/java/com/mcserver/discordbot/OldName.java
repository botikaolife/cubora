package com.mcserver.discordbot;

import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerLoginEvent;
import org.bukkit.permissions.Permission;
import org.bukkit.permissions.PermissionAttachmentInfo;
import org.bukkit.permissions.PermissionDefault;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.io.IOException;
import java.nio.charset.CharacterCodingException;
import java.nio.file.DirectoryStream;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Cubora had another name up to 1.0.0-beta.2. This class is all that still knows it: it moves the data of a server from
 * then, and lets permissions, items and signs from then keep their meaning. On a new server it does nothing.
 *
 * <p>What the database holds is renamed in {@code db/Migrations}. The worlds of the plot, island and hub modules keep
 * the folder they were made with ({@code ModeWorlds}), because players, claims and other plugins refer to them.
 */
public final class OldName implements Listener {

    private static final String PLUGIN = "Minecord";
    private static final String PREFIX = "minecord";
    public static final String DATABASE = PREFIX + ".db";
    public static final String TOKEN_VARIABLE = "MINECORD_TOKEN";
    public static final String PROFILE = PREFIX + "-profile";
    private static final String NOW = "cubora";
    /** Copies and other people's data: never rewritten. */
    private static final Set<String> LEAVE = Set.of("backups", "exports", "datamove", "sounds", "restore");

    /** What an owner's file may say, by hand or copied from an example. Words in their own texts stay. */
    private static final Map<Pattern, String> WORDS = new LinkedHashMap<>();

    static {
        WORDS.put(Pattern.compile("plugins/Minecord\\b"), "plugins/Cubora");
        WORDS.put(Pattern.compile("(?<![\\w.])/minecord\\b"), "/cubora");
        WORDS.put(Pattern.compile("(?<![\\w/])minecord(?=[.:]|-profile\\b| (?:reload|check|report)\\b)"), NOW);
        WORDS.put(Pattern.compile("%minecord_"), "%cubora_");
        WORDS.put(Pattern.compile("\\bMinecord(?= (?:help|settings|setup)\\b)"), "Cubora");
        WORDS.put(Pattern.compile("MINECORD_TOKEN"), "CUBORA_TOKEN");
    }

    private static final Pattern COMMENT = Pattern.compile("^\\s*#.*");
    private static final List<PersistentDataType<?, ?>> TYPES = List.of(PersistentDataType.BYTE, PersistentDataType.LONG, PersistentDataType.STRING);

    private final Set<String> known = new java.util.HashSet<>();

    // ---- files, before anything is read

    /** The old plugin when it is on this server as well. Both at once would use the same bot and the same commands. */
    static Plugin beside() {
        for (Plugin p : Bukkit.getPluginManager().getPlugins()) if (p.getName().equals(PLUGIN)) return p;
        return null;
    }

    /**
     * Brings the data folder over. Can be stopped at any point and goes on at the next start.
     *
     * @return true when there was something to bring over
     * @throws IOException when it did not work: Cubora must not start then, or it would begin with an empty database
     */
    static boolean bringAlong(Path data) throws IOException {
        Path before = data.resolveSibling(PLUGIN);
        boolean moved = false;
        // With a database on both sides the newer one counts, and the older stays where it is for a look.
        if (Files.isDirectory(before) && !Files.exists(data.resolve(NOW + ".db")) && !Files.exists(data.resolve(DATABASE))) {
            moved = true;
            if (!Files.exists(data)) Files.move(before, data);
            else merge(before, data);
        }
        return files(data) | files(data.resolve("restore")) | moved;
    }

    /** The database goes last: as long as it is on the old side, the next start goes on here. */
    private static void merge(Path before, Path data) throws IOException {
        List<Path> all = new ArrayList<>(children(before));
        all.sort(java.util.Comparator.comparing(p -> p.getFileName().toString().equals(DATABASE)));
        for (Path from : all) {
            Path to = data.resolve(from.getFileName());
            if (!Files.exists(to)) Files.move(from, to);
        }
        if (children(before).isEmpty()) Files.delete(before);
    }

    private static List<Path> children(Path folder) throws IOException {
        List<Path> out = new ArrayList<>();
        try (DirectoryStream<Path> in = Files.newDirectoryStream(folder)) {
            in.forEach(out::add);
        }
        return out;
    }

    /** Renames what a data folder from before holds. The database goes last, because it tells whether this was done. */
    public static boolean files(Path data) throws IOException {
        Path old = data.resolve(DATABASE);
        if (!Files.exists(old) || Files.exists(data.resolve(NOW + ".db"))) return false;
        Files.walkFileTree(data, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path d, BasicFileAttributes a) {
                String name = d.getFileName().toString();
                return !d.equals(data) && d.getParent().equals(data) && (LEAVE.contains(name) || name.startsWith("before-restore-")) ? FileVisitResult.SKIP_SUBTREE : FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path f, BasicFileAttributes a) throws IOException {
                if (a.isRegularFile() && f.getFileName().toString().endsWith(".yml")) rewrite(f);
                return FileVisitResult.CONTINUE;
            }
        });
        for (Path f : children(data)) {
            String name = f.getFileName().toString();
            if (name.startsWith(PREFIX) && !name.equals(DATABASE)) Files.move(f, f.resolveSibling(NOW + name.substring(PREFIX.length())), StandardCopyOption.REPLACE_EXISTING);
        }
        Files.move(old, data.resolve(NOW + ".db"));
        return true;
    }

    private static void rewrite(Path file) throws IOException {
        String before;
        try {
            before = Files.readString(file);
        } catch (CharacterCodingException e) {
            return; // not ours to guess
        }
        String after = text(before);
        if (after.equals(before)) return;
        Path part = file.resolveSibling(file.getFileName() + ".part");
        Files.copy(file, part, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.COPY_ATTRIBUTES); // keeps who may read it
        Files.writeString(part, after);
        Files.move(part, file, StandardCopyOption.REPLACE_EXISTING);
    }

    static String text(String yaml) {
        StringBuilder out = new StringBuilder();
        for (String line : yaml.split("(?<=\n)")) {
            String now = line;
            for (Map.Entry<Pattern, String> w : WORDS.entrySet()) now = w.getKey().matcher(now).replaceAll(w.getValue());
            if (COMMENT.matcher(now.stripTrailing()).matches()) now = now.replaceAll("Mine[cC]ord", "Cubora");
            out.append(now);
        }
        return out.toString();
    }

    // ---- marks on items, signs, animals and players

    /** The value under a key, also when it was written under the old name. */
    public static <T, Z> Z get(PersistentDataContainer c, NamespacedKey key, PersistentDataType<T, Z> type) {
        Z now = c.get(key, type);
        return now != null ? now : c.get(old(key), type);
    }

    public static boolean has(PersistentDataContainer c, NamespacedKey key, PersistentDataType<?, ?> type) {
        return c.has(key, type) || c.has(old(key), type);
    }

    private static NamespacedKey old(NamespacedKey key) {
        return new NamespacedKey(PREFIX, key.getKey());
    }

    private static void renameMarks(PersistentDataContainer c) {
        for (NamespacedKey key : Set.copyOf(c.getKeys())) {
            if (!key.getNamespace().equals(PREFIX)) continue;
            for (PersistentDataType<?, ?> type : TYPES) if (move(c, key, type)) break;
        }
    }

    private static <T, Z> boolean move(PersistentDataContainer c, NamespacedKey from, PersistentDataType<T, Z> type) {
        if (!c.has(from, type)) return false;
        NamespacedKey to = new NamespacedKey(NOW, from.getKey());
        if (!c.has(to, type)) c.set(to, type, c.get(from, type));
        c.remove(from);
        return true;
    }

    // ---- permissions that a permissions plugin still gives under the old name

    /** {@code node} as it is called now. */
    public static String permission(String node) {
        return node.startsWith(PREFIX + ".") ? NOW + node.substring(PREFIX.length()) : node;
    }

    /** Teaches the server that a permission from before means the one of today. Refusing one refuses the other too. */
    private void understand(Player p) {
        List<String> fresh = new ArrayList<>();
        for (PermissionAttachmentInfo info : p.getEffectivePermissions()) {
            String node = info.getPermission().toLowerCase(Locale.ROOT);
            if (node.startsWith(PREFIX + ".") && known.add(node)) fresh.add(node);
        }
        if (fresh.isEmpty()) return;
        for (String node : fresh) {
            String now = permission(node);
            Map<String, Boolean> means = new LinkedHashMap<>();
            means.put(now, true);
            if (now.endsWith(".*")) {
                String below = now.substring(0, now.length() - 1);
                for (Permission each : Bukkit.getPluginManager().getPermissions()) if (each.getName().startsWith(below)) means.put(each.getName(), true);
            }
            if (Bukkit.getPluginManager().getPermission(node) == null) Bukkit.getPluginManager().addPermission(new Permission(node, PermissionDefault.FALSE, means));
        }
        p.recalculatePermissions();
    }

    /** Before the checks at the door, such as maintenance mode. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onLogin(PlayerLoginEvent e) {
        understand(e.getPlayer());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onJoin(PlayerJoinEvent e) {
        understand(e.getPlayer());
        renameMarks(e.getPlayer().getPersistentDataContainer());
    }

    static String fileOf(Plugin plugin) {
        try {
            return new File(plugin.getClass().getProtectionDomain().getCodeSource().getLocation().toURI()).getName();
        } catch (Exception e) {
            return PREFIX + ".jar";
        }
    }
}
