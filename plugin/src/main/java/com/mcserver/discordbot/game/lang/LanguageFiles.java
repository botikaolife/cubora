package com.mcserver.discordbot.game.lang;

import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Reads the wording: what ships in the jar, with the owner's files in {@code plugins/Minecord/lang/} on top. An owner's
 * file only holds what should differ, so an update can bring new texts without touching it.
 */
public final class LanguageFiles {

    /** Languages in the jar, besides English. */
    public static final List<String> BUNDLED = List.of("de", "es", "fr");
    private static final Pattern CODE = Pattern.compile("[a-z]{2,3}(_[a-z]{2,4})?");
    private static final String README = """
            # Your own wording. Left: the English text as Minecord has it. Right: what players see instead.
            # {1}, {2} ... are the parts that change, such as names and numbers. & gives colours: &a is green.
            # Look up the exact English text with /messages find <word>. Then use /messages reload.
            # This file is for English. For another language make de.yml, es.yml, fr.yml, pt.yml and so on.
            #
            # "You don't have permission.": "Sorry, that is for staff."
            # "This chunk belongs to {1}.": "Hands off! This land is {1}'s."
            """;

    private LanguageFiles() { }

    public static boolean isCode(String code) {
        return CODE.matcher(code).matches();
    }

    /** Every language there is something for. Blocking. */
    public static Map<String, Phrases> load(Path folder, Consumer<String> warn) throws IOException {
        Files.createDirectories(folder);
        Path english = folder.resolve("en.yml");
        if (!Files.exists(english)) Files.writeString(english, README);
        Map<String, Map<String, String>> texts = new TreeMap<>();
        for (String code : BUNDLED) texts.put(code, bundled(code));
        try (Stream<Path> files = Files.list(folder)) {
            for (Path file : files.sorted().toList()) {
                String name = file.getFileName().toString();
                if (!name.endsWith(".yml")) continue;
                String code = name.substring(0, name.length() - 4);
                if (!isCode(code)) {
                    warn.accept("lang/" + name + " was skipped: name it after a language, such as de.yml or pt_br.yml.");
                    continue;
                }
                try {
                    texts.computeIfAbsent(code, c -> new LinkedHashMap<>()).putAll(parse(Files.readString(file)));
                } catch (InvalidConfigurationException e) {
                    warn.accept("lang/" + name + " could not be read: " + String.valueOf(e.getMessage()).lines().findFirst().orElse(""));
                }
            }
        }
        Map<String, Phrases> out = new TreeMap<>();
        texts.forEach((code, entries) -> out.put(code, Phrases.of(entries, m -> warn.accept("lang/" + code + ".yml " + m))));
        return out;
    }

    static Map<String, String> parse(String yaml) throws InvalidConfigurationException {
        YamlConfiguration config = new YamlConfiguration();
        config.options().pathSeparator('\u0000'); // sentences have dots in them
        config.loadFromString(yaml);
        Map<String, String> out = new LinkedHashMap<>();
        for (String key : config.getKeys(false)) out.put(key, config.isConfigurationSection(key) ? "" : String.valueOf(config.get(key)));
        return out;
    }

    public static Map<String, String> bundled(String code) {
        try {
            return parse(resource("lang/" + code + ".yml"));
        } catch (InvalidConfigurationException e) {
            throw new IllegalStateException("lang/" + code + ".yml in the jar is broken", e);
        }
    }

    /** Every English text that can be changed, for {@code /messages find}. */
    public static List<String> known() {
        return resource("lang/messages.txt").lines().filter(l -> !l.isBlank() && !l.startsWith("#")).toList();
    }

    private static String resource(String name) {
        try (InputStream in = LanguageFiles.class.getClassLoader().getResourceAsStream(name)) {
            if (in == null) throw new IllegalStateException(name + " is missing in the jar");
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                return String.join("\n", reader.lines().toList());
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
