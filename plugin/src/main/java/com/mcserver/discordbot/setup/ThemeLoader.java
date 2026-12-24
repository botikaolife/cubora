package com.mcserver.discordbot.setup;

import net.dv8tion.jda.api.utils.data.DataArray;
import net.dv8tion.jda.api.utils.data.DataObject;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.net.URISyntaxException;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.stream.Stream;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/**
 * Reads the themes of {@code /setup}. A theme is one JSON file: usually a {@link Look} (names, emojis, colours), or a
 * whole layout with its own {@code roles} and {@code categories}. The shipped ones are read from the jar, so an update
 * brings new ones; files in {@code plugins/Cubora/themes/} are added, and one with a shipped id replaces it. A
 * broken file is skipped with a warning and never stops the plugin.
 */
public final class ThemeLoader {

    private static final String FOLDER = "themes/";

    /** Everything {@code /setup} can offer. */
    public record Library(List<Look> looks, List<Theme> layouts) {
        /** The look with this id, or null. A shipped one that is gone gives the default. */
        public Look look(String id) {
            for (Look look : looks) if (look.id().equals(id)) return look;
            return GONE.contains(id) && layout(id) == null ? look(SetupChoices.DEFAULT_LOOK) : null;
        }

        public Theme layout(String id) {
            for (Theme layout : layouts) if (layout.id().equals(id)) return layout;
            return null;
        }

        /** The theme of these answers with the admin's own changes, or null when that theme file is gone. @throws IllegalArgumentException when the changes leave nothing usable */
        public Theme theme(SetupChoices choices) {
            Theme base = base(choices);
            return base == null ? null : choices.apply(base);
        }

        /** The same without the admin's own changes: what the Customize screen starts from. */
        public Theme base(SetupChoices choices) {
            Look look = look(choices.look());
            return look != null ? Blueprint.compose(choices, look) : layout(choices.look());
        }
    }

    /** The five layouts of 1.0.0-beta.1, which copied them into the folder. An unedited copy is not the owner's own theme. */
    private static final Set<String> OLD_COPIES = Set.of(
            "9114d76cebb7725ebafbffec56e3dbc5f19da0554b8ff69383e29b78ebb8ee53",
            "5cbc455f808b659bfde8a7cec848592bf7a93beeebb91a2f20d1cdc7b9f48644",
            "9fcae54ff6fd632b0f89ea7a935b830671be64ee47f0d410c857d95ec27635da",
            "7f33413e665f9daa7e2dd24f32ee5236bf41db6fe008337b34405a6e5c81c13e",
            "f1fcfaf65125d9e93d7959afab25984fdd2c8fe5cb3950f85729cb67300b2305");

    /** Themes of 1.0.0-beta.2 that are not shipped any more; servers built with one still name it. */
    private static final Set<String> GONE = Set.of("arcade", "cozy", "kingdom", "nether", "starlight");

    private static final Pattern ID = Pattern.compile("[a-z0-9-]{1,32}");

    private ThemeLoader() { }

    /** @throws IllegalArgumentException with a plain-language reason when the theme is invalid */
    public static Theme parse(String json) {
        DataObject root = DataObject.fromJson(json);
        String id = root.getString("id", "").toLowerCase(Locale.ROOT);
        if (!ID.matcher(id).matches()) throw new IllegalArgumentException("id must be 1-32 characters: a-z, 0-9, -");
        if (id.equals(CustomTheme.ID)) throw new IllegalArgumentException("the id " + CustomTheme.ID + " is reserved for a server's own saved layout");
        String name = root.getString("name", id);
        String description = root.getString("description", "");

        Set<String> keys = new HashSet<>();
        List<Theme.RoleDef> roles = new ArrayList<>();
        DataArray roleArray = root.hasKey("roles") ? root.getArray("roles") : DataArray.empty();
        for (int i = 0; i < roleArray.length(); i++) {
            DataObject r = roleArray.getObject(i);
            String key = requireKey(r, "role", keys);
            List<String> perms = new ArrayList<>();
            if (r.hasKey("permissions")) {
                DataArray p = r.getArray("permissions");
                for (int j = 0; j < p.length(); j++) {
                    String perm = p.getString(j).toUpperCase(Locale.ROOT);
                    if (!Theme.SAFE_PERMISSIONS.contains(perm)) {
                        throw new IllegalArgumentException("role " + key + ": permission " + perm + " is not allowed in themes");
                    }
                    perms.add(perm);
                }
            }
            roles.add(new Theme.RoleDef(key, limit(r.getString("name", key), 100), color(r.getString("color", "#99aab5")),
                    r.getBoolean("hoist", false), r.getBoolean("staff", false), List.copyOf(perms)));
        }

        List<Theme.CategoryDef> categories = new ArrayList<>();
        DataArray catArray = root.hasKey("categories") ? root.getArray("categories") : DataArray.empty();
        for (int i = 0; i < catArray.length(); i++) {
            DataObject c = catArray.getObject(i);
            String catKey = requireKey(c, "category", keys);
            Theme.Access catAccess = access(c.getString("access", "public"));
            String catFeature = feature(c.getString("feature", ""));
            List<Theme.ChannelDef> channels = new ArrayList<>();
            DataArray chArray = c.hasKey("channels") ? c.getArray("channels") : DataArray.empty();
            for (int j = 0; j < chArray.length(); j++) {
                DataObject ch = chArray.getObject(j);
                String chKey = requireKey(ch, "channel", keys);
                Theme.Kind kind = ch.getString("type", "text").equalsIgnoreCase("voice") ? Theme.Kind.VOICE : Theme.Kind.TEXT;
                String chFeature = feature(ch.getString("feature", kind == Theme.Kind.VOICE ? "voice" : ""));
                Theme.Access chAccess = ch.hasKey("access") ? access(ch.getString("access")) : catAccess;
                ThemeRules.requireChannelAccess(chKey, chAccess, catKey, catAccess);
                channels.add(new Theme.ChannelDef(chKey, Theme.channelName(ch.getString("name", chKey), kind),
                        kind, limit(ch.getString("topic", ""), 1000), chAccess, chFeature));
            }
            categories.add(new Theme.CategoryDef(catKey, limit(c.getString("name", catKey), 100), catAccess, catFeature, List.copyOf(channels)));
        }

        ThemeRules.requireDistinctNames(roles, categories);

        Map<String, String> bindings = new LinkedHashMap<>();
        if (root.hasKey("bindings")) {
            DataObject b = root.getObject("bindings");
            for (String key : b.keys()) {
                if (!Theme.BINDING_KEYS.contains(key)) throw new IllegalArgumentException("unknown binding " + key);
                String ref = b.getString(key);
                if (!keys.contains(ref)) throw new IllegalArgumentException("binding " + key + " points at unknown key " + ref);
                bindings.put(key, ref);
            }
        }
        return new Theme(id, limit(name, 50), limit(description, 200), List.copyOf(roles), List.copyOf(categories), Map.copyOf(bindings));
    }

    /** The shipped themes plus the owner's own files; a file that cannot be used is reported through {@code warn}. */
    public static Library load(File dir, Consumer<String> warn) {
        Map<String, Look> looks = new LinkedHashMap<>();
        for (Look look : bundled()) looks.put(look.id(), look);
        Map<String, Theme> layouts = new LinkedHashMap<>();
        File[] files = dir.listFiles((d, n) -> n.endsWith(".json"));
        if (files == null) files = new File[0];
        java.util.Arrays.sort(files);
        Set<String> seen = new HashSet<>();
        for (File file : files) {
            try {
                String json = Files.readString(file.toPath(), StandardCharsets.UTF_8);
                if (OLD_COPIES.contains(sha256(json.replace("\r\n", "\n")))) continue;
                DataObject root = DataObject.fromJson(json);
                boolean layout = root.hasKey("roles") || root.hasKey("categories");
                Theme theme = layout ? parse(json) : null;
                Look look = layout ? null : Look.parse(json);
                String id = layout ? theme.id() : look.id();
                if (!seen.add(id)) {
                    warn.accept("Theme file " + file.getName() + " repeats the id " + id + " - skipped.");
                } else if (layout) {
                    looks.remove(id);
                    layouts.put(id, theme);
                } else {
                    looks.put(id, look);
                }
            } catch (IOException | RuntimeException e) {
                warn.accept("Theme file " + file.getName() + " is invalid and was skipped: " + e.getMessage());
            }
        }
        return new Library(List.copyOf(looks.values()), List.copyOf(layouts.values()));
    }

    /** Every look in the jar, the default one first. There is no list to keep: a new file is found by itself. */
    public static List<Look> bundled() {
        List<Look> looks = new ArrayList<>();
        try {
            Path source = Path.of(ThemeLoader.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            if (Files.isDirectory(source)) {
                try (Stream<Path> files = Files.list(source.resolve(FOLDER))) {
                    for (Path file : files.filter(f -> f.toString().endsWith(".json")).sorted().toList()) looks.add(Look.parse(Files.readString(file)));
                }
            } else {
                try (JarFile jar = new JarFile(source.toFile())) {
                    for (JarEntry entry : jar.stream().filter(e -> e.getName().startsWith(FOLDER) && e.getName().endsWith(".json"))
                            .sorted(Comparator.comparing(JarEntry::getName)).toList()) {
                        try (InputStream in = jar.getInputStream(entry)) {
                            looks.add(Look.parse(new String(in.readAllBytes(), StandardCharsets.UTF_8)));
                        }
                    }
                }
            }
        } catch (IOException | URISyntaxException e) {
            throw new IllegalStateException("cannot read the shipped themes", e);
        }
        looks.sort(Comparator.comparing(look -> !look.id().equals(SetupChoices.DEFAULT_LOOK)));
        return looks;
    }

    private static String sha256(String text) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String requireKey(DataObject o, String what, Set<String> keys) {
        String key = o.getString("key", "").toLowerCase(Locale.ROOT);
        if (!ID.matcher(key).matches()) throw new IllegalArgumentException(what + " needs a key of a-z, 0-9, -");
        if (!keys.add(key)) throw new IllegalArgumentException("the key " + key + " is used twice");
        return key;
    }

    private static Theme.Access access(String value) {
        return switch (value.toLowerCase(Locale.ROOT)) {
            case "read-only", "readonly" -> Theme.Access.READ_ONLY;
            case "staff" -> Theme.Access.STAFF;
            default -> Theme.Access.PUBLIC;
        };
    }

    private static String feature(String value) {
        String f = value == null ? "" : value.toLowerCase(Locale.ROOT);
        if (!f.isEmpty() && !Theme.FEATURES.contains(f)) throw new IllegalArgumentException("unknown feature " + f);
        return f;
    }

    static int color(String hex) {
        try {
            return Integer.parseInt(hex.replace("#", ""), 16) & 0xFFFFFF;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("bad colour " + hex);
        }
    }

    private static String limit(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max);
    }
}
