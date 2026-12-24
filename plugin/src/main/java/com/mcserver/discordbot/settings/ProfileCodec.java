package com.mcserver.discordbot.settings;

import com.mcserver.discordbot.OldName;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.yaml.snakeyaml.DumperOptions;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import org.yaml.snakeyaml.error.YAMLException;
import org.yaml.snakeyaml.representer.Representer;

/**
 * Server profiles as YAML text, for export, import and storage. Reading is strict about the format version and
 * forgiving about content: a module or setting this build does not know, or a value it refuses, is left out and
 * named in {@link Decoded#skipped}, so a file from another server or version still loads. Plain data only: no
 * object tags are honoured.
 */
public final class ProfileCodec {

    public static final int FORMAT = 1;
    public static final int MAX_CHARS = 64 * 1024;

    /** Values that describe what is happening right now, not how a server is set up. Never part of a profile. */
    private static final Set<String> LIVE_STATE = Set.of("staff.maintenance-mode", "seasons.season", "hearts.season", "hardcore.season");

    public record Decoded(ServerProfile profile, List<String> skipped) { }

    private ProfileCodec() { }

    /** Whether a setting may be part of a profile: it exists, belongs to a Minecraft module and is not live state. */
    public static boolean allowed(ModuleRegistry registry, String key) {
        return refusal(registry, key) == null;
    }

    /** Why a key cannot be in a profile, or null when it can. */
    public static String refusal(ModuleRegistry registry, String key) {
        SettingDefinition def = registry.setting(key);
        if (def == null) return "unknown here";
        if (registry.module(def.moduleId()).side() != ModuleSide.MINECRAFT) return "belongs to the Discord side, which profiles do not change";
        if (LIVE_STATE.contains(key)) return "is live state, not a server setup choice";
        return null;
    }

    public static String encode(ServerProfile profile) {
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("cubora-profile", FORMAT);
        root.put("id", profile.id());
        root.put("name", profile.name());
        root.put("description", profile.description());
        if (!profile.basedOn().isEmpty()) root.put("based-on", profile.basedOn());
        Map<String, Object> modules = new LinkedHashMap<>();
        Map<String, Object> settings = new LinkedHashMap<>();
        for (Map.Entry<String, String> e : profile.values().entrySet()) {
            String key = e.getKey();
            if (key.endsWith(".enabled")) modules.put(key.substring(0, key.length() - ".enabled".length()), Boolean.parseBoolean(e.getValue()));
            else settings.put(key, e.getValue());
        }
        root.put("modules", modules);
        root.put("settings", settings);
        DumperOptions options = new DumperOptions();
        options.setDefaultFlowStyle(DumperOptions.FlowStyle.BLOCK);
        options.setWidth(200);
        return new Yaml(new SafeConstructor(new LoaderOptions()), new Representer(options), options).dump(root);
    }

    /** @throws SettingException when the text is not a profile this build can read */
    public static Decoded decode(String text, ModuleRegistry registry) {
        if (text == null || text.length() > MAX_CHARS) throw new SettingException("That profile file is too large (64 KB at most).");
        Object loaded;
        try {
            LoaderOptions options = new LoaderOptions();
            options.setAllowDuplicateKeys(false);
            options.setMaxAliasesForCollections(0);
            loaded = new Yaml(new SafeConstructor(options)).load(text);
        } catch (YAMLException e) {
            throw new SettingException("That file is not valid YAML.");
        }
        if (!(loaded instanceof Map<?, ?> root) || !(root.get(root.containsKey(OldName.PROFILE) ? OldName.PROFILE : "cubora-profile") instanceof Number format)) {
            throw new SettingException("That file is not a Cubora profile (cubora-profile: 1 is missing).");
        }
        if (format.intValue() != FORMAT) {
            throw new SettingException("That profile uses format " + format + "; this version reads format " + FORMAT + ".");
        }
        List<String> skipped = new ArrayList<>();
        Map<String, String> values = new LinkedHashMap<>();
        for (Map.Entry<?, ?> e : section(root, "modules").entrySet()) {
            read(registry, String.valueOf(e.getKey()).toLowerCase(Locale.ROOT) + ".enabled", e.getValue(), values, skipped);
        }
        for (Map.Entry<?, ?> e : section(root, "settings").entrySet()) {
            String key = String.valueOf(e.getKey());
            if (key.endsWith(".enabled")) skipped.add(key + " (switches belong under modules:)");
            else read(registry, key, e.getValue(), values, skipped);
        }
        return new Decoded(new ServerProfile(string(root, "id").toLowerCase(Locale.ROOT), string(root, "name"), string(root, "description"),
                string(root, "based-on"), values), skipped);
    }

    private static Map<?, ?> section(Map<?, ?> root, String name) {
        Object value = root.get(name);
        if (value == null) return Map.of();
        if (value instanceof Map<?, ?> map) return map;
        throw new SettingException(name + ": must be a list of \"name: value\" lines.");
    }

    private static String string(Map<?, ?> root, String key) {
        Object value = root.get(key);
        return value == null ? "" : String.valueOf(value);
    }

    private static void read(ModuleRegistry registry, String key, Object raw, Map<String, String> into, List<String> skipped) {
        String refusal = refusal(registry, key);
        if (refusal != null) {
            skipped.add(key + " (" + refusal + ")");
            return;
        }
        SettingDefinition def = registry.setting(key);
        try {
            if (raw == null || raw instanceof Map || raw instanceof Iterable) throw new SettingException("not a single value");
            into.put(key, def.type().normalise(key, String.valueOf(raw), def.min(), def.max()));
        } catch (SettingException e) {
            skipped.add(key + " (value not accepted)");
        }
    }
}
