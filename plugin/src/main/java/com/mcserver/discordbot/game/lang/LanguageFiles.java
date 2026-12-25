package com.mcserver.discordbot.game.lang;

import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Reads the wording: the translations in the jar (the repository's {@code translations/<code>/} folders), with the
 * owner's files in {@code plugins/Cubora/lang/} on top. An owner's file only holds what should differ, so an update can
 * bring new texts without touching it. Adding a language is adding a folder; no code names them.
 */
public final class LanguageFiles {

    /**
     * What the plugin reads of each language's folder. The launcher's own file is not for it. {@code all} is the one
     * file a translator can send with everything; a line in the other files wins over it.
     */
    static final List<String> PARTS = List.of("all", "minecraft", "discord");
    private static final String ROOT = "translations/";
    private static final Pattern CODE = Pattern.compile("[a-z]{2,3}(_[a-z]{2,4})?");
    private static final String README = """
            # Your own wording. Left: the English text as Cubora has it. Right: what people see instead.
            # {1}, {2} ... are the parts that change, such as names and numbers. & gives colours in Minecraft: &a is green.
            # Look up the exact English text with /messages find <word>. Then use /messages reload.
            # This file is for English. For another language make a file named after it, such as hu.yml or pt_br.yml.
            #
            # "You don't have permission.": "Sorry, that is for staff."
            # "This chunk belongs to {1}.": "Hands off! This land is {1}'s."
            """;

    /** What players read in Minecraft, and what the bot writes on Discord, each by language code. */
    public record Loaded(Map<String, Phrases> minecraft, Map<String, Phrases> discord) { }

    private LanguageFiles() { }

    public static boolean isCode(String code) {
        return CODE.matcher(code).matches();
    }

    /** Every language there is something for. Blocking. */
    public static Loaded load(Path folder, Consumer<String> warn) throws IOException {
        Files.createDirectories(folder);
        Path english = folder.resolve("en.yml");
        if (!Files.exists(english)) Files.writeString(english, README);
        Map<String, Map<String, String>> texts = new TreeMap<>();
        for (String code : bundledCodes()) texts.put(code, bundled(code));
        try (Stream<Path> files = Files.list(folder)) {
            for (Path file : files.sorted().toList()) {
                String name = file.getFileName().toString();
                if (!name.endsWith(".yml")) continue;
                String code = name.substring(0, name.length() - 4);
                if (!isCode(code)) {
                    warn.accept("lang/" + name + " was skipped: name it after a language, such as hu.yml or pt_br.yml.");
                    continue;
                }
                try {
                    texts.computeIfAbsent(code, c -> new LinkedHashMap<>()).putAll(parse(Files.readString(file)));
                } catch (InvalidConfigurationException e) {
                    warn.accept("lang/" + name + " could not be read: " + String.valueOf(e.getMessage()).lines().findFirst().orElse(""));
                }
            }
        }
        Map<String, Phrases> minecraft = new TreeMap<>();
        Map<String, Phrases> discord = new TreeMap<>();
        texts.forEach((code, entries) -> {
            minecraft.put(code, Phrases.of(entries, m -> warn.accept(code + ": " + m)));
            discord.put(code, Phrases.plain(entries)); // the same entries, so problems are only named once
        });
        return new Loaded(minecraft, discord);
    }

    /** The languages that have a folder in the jar (or, in tests, on the class path), besides English. */
    public static List<String> bundledCodes() {
        try {
            Path at = Path.of(LanguageFiles.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            Stream<String> names;
            if (Files.isDirectory(at)) {
                Path root = at.resolveSibling("classes").resolve(ROOT);
                try (Stream<Path> found = Files.list(root)) {
                    names = found.map(p -> p.getFileName().toString()).toList().stream();
                }
            } else {
                try (ZipFile jar = new ZipFile(at.toFile())) {
                    names = jar.stream().map(ZipEntry::getName).filter(n -> n.startsWith(ROOT) && n.endsWith(".yml"))
                            .map(n -> n.substring(ROOT.length()).split("/")[0]).toList().stream();
                }
            }
            return names.filter(n -> isCode(n) && !n.equals("en")).distinct().sorted().toList();
        } catch (IOException | URISyntaxException e) {
            throw new IllegalStateException("The translations in the jar can't be listed", e);
        }
    }

    /** What the jar has for a language. A line that is still "" is not translated and left out. */
    public static Map<String, String> bundled(String code) {
        Map<String, String> out = new LinkedHashMap<>();
        for (String part : PARTS) {
            String name = ROOT + code + "/" + part + ".yml";
            if (LanguageFiles.class.getClassLoader().getResource(name) == null) continue;
            try {
                parse(resource(name)).forEach((from, to) -> {
                    if (!from.startsWith("@") && !to.isBlank()) out.put(from, to);
                });
            } catch (InvalidConfigurationException e) {
                throw new IllegalStateException(name + " in the jar is broken", e);
            }
        }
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

    /** Every English text that can be changed, for {@code /messages find}. */
    public static List<String> known() {
        try {
            List<String> out = new ArrayList<>(parse(resource(ROOT + "en/minecraft.yml")).keySet());
            out.addAll(parse(resource(ROOT + "en/discord.yml")).keySet());
            return out.stream().distinct().toList();
        } catch (InvalidConfigurationException e) {
            throw new IllegalStateException("The English list in the jar is broken", e);
        }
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
