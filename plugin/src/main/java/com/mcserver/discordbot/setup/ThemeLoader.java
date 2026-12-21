package com.mcserver.discordbot.setup;

import net.dv8tion.jda.api.utils.data.DataArray;
import net.dv8tion.jda.api.utils.data.DataObject;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/**
 * Reads theme JSON. A broken theme is skipped with a warning and never stops the plugin.
 * Bundled themes are copied into {@code plugins/Minecord/themes/} on first run so owners can edit them.
 */
public final class ThemeLoader {

    public static final List<String> BUNDLED = List.of("survival", "creative", "pvp", "community", "minimal");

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

    /** Loads every {@code *.json} in the folder; invalid files are reported through {@code warn} and skipped. */
    public static List<Theme> loadFolder(File dir, Consumer<String> warn) {
        List<Theme> themes = new ArrayList<>();
        File[] files = dir.listFiles((d, n) -> n.endsWith(".json"));
        if (files == null) return themes;
        java.util.Arrays.sort(files);
        Set<String> seen = new HashSet<>();
        for (File file : files) {
            try {
                Theme theme = parse(Files.readString(file.toPath(), StandardCharsets.UTF_8));
                if (!seen.add(theme.id())) {
                    warn.accept("Theme file " + file.getName() + " repeats the id " + theme.id() + " - skipped.");
                    continue;
                }
                themes.add(theme);
            } catch (IOException | RuntimeException e) {
                warn.accept("Theme file " + file.getName() + " is invalid and was skipped: " + e.getMessage());
            }
        }
        return themes;
    }

    /** Reads a bundled theme straight from the jar (used when the folder has nothing usable). */
    public static Theme loadBundled(ClassLoader loader, String id) {
        try (InputStream in = loader.getResourceAsStream("themes/" + id + ".json")) {
            if (in == null) throw new IllegalArgumentException("missing bundled theme " + id);
            return parse(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new IllegalArgumentException("cannot read bundled theme " + id, e);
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

    private static int color(String hex) {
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
