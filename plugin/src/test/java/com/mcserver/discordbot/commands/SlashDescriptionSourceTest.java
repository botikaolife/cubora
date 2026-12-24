package com.mcserver.discordbot.commands;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * Reads the shipped sources (no Discord connection, no command objects needed) and checks every description that
 * Discord limits to 100 characters, so a long one fails the build instead of being cut at start-up. Also ties the
 * command count to the code: the names found in the sources must equal the specs plus the native commands.
 *
 * Runs with the plugin directory as the working directory (Maven does that); it also finds {@code plugin/}.
 */
class SlashDescriptionSourceTest {

    private static final String LIT = "\"((?:[^\"\\\\]|\\\\.)*)\"";
    private static final Pattern SLASH = Pattern.compile("Commands\\.slash\\(\\s*\"([^\"]+)\"\\s*,\\s*" + LIT);
    private static final Pattern OPTION = Pattern.compile("new OptionData\\(\\s*OptionType\\.\\w+\\s*,\\s*\"([^\"]*)\"\\s*,\\s*" + LIT);
    private static final Pattern SUB = Pattern.compile("new Subcommand(?:Group)?Data\\(\\s*\"([^\"]+)\"\\s*,\\s*" + LIT);
    private static final Pattern DESCRIPTION = Pattern.compile("getDescription\\(\\)\\s*\\{\\s*return\\s*((?:" + LIT + "|[^;\"])+);\\s*\\}", Pattern.DOTALL);
    private static final Pattern NAME = Pattern.compile("getName\\(\\)\\s*\\{\\s*return\\s*\"([^\"]*)\"");
    private static final Pattern STRING = Pattern.compile(LIT);
    /** A non-literal part of a description (a number, a field) is assumed to be at most this long. */
    private static final int DYNAMIC_PART = 20;

    private static Path root() {
        for (String candidate : new String[] {"src/main/java", "plugin/src/main/java"}) {
            Path p = Path.of(candidate);
            if (Files.isDirectory(p)) return p;
        }
        throw new IllegalStateException("cannot find src/main/java from " + Path.of("").toAbsolutePath());
    }

    private static Path resources() {
        return root().getParent().resolve("resources");
    }

    private static List<Path> sources() throws IOException {
        try (Stream<Path> s = Files.walk(root())) {
            return s.filter(f -> f.toString().endsWith(".java")).sorted().toList();
        }
    }

    private static String read(Path p) throws IOException {
        return Files.readString(p);
    }

    /** Length of a Java string literal's content after the common escapes are resolved. */
    private static int literalLength(String raw) {
        return raw.replace("\\\"", "\"").replace("\\\\", "\\").replace("\\n", "\n").length();
    }

    @Test
    void everyLiteralSlashOptionAndSubcommandDescriptionFits() throws IOException {
        int seen = 0;
        List<String> problems = new ArrayList<>();
        for (Path file : sources()) {
            String text = read(file);
            for (Pattern pattern : List.of(SLASH, OPTION, SUB)) {
                Matcher m = pattern.matcher(text);
                while (m.find()) {
                    seen++;
                    int length = literalLength(m.group(m.groupCount()));
                    if (length < 1 || length > SlashText.MAX_DESCRIPTION) {
                        problems.add(file.getFileName() + " " + m.group(1) + ": " + length + " characters");
                    }
                    if (!SlashSpecs.isValidName(m.group(1))) problems.add(file.getFileName() + ": invalid name " + m.group(1));
                }
            }
        }
        assertTrue(seen >= 8, "the scan found only " + seen + " declarations, the patterns no longer match the code");
        assertTrue(problems.isEmpty(), String.join("\n", problems));
    }

    @Test
    void everyCommandDescriptionFitsEvenWithItsDynamicParts() throws IOException {
        int seen = 0;
        List<String> problems = new ArrayList<>();
        for (Path file : sources()) {
            Matcher m = DESCRIPTION.matcher(read(file));
            if (!m.find()) continue;
            seen++;
            String expression = m.group(1);
            Matcher literals = STRING.matcher(expression);
            int length = 0;
            int literalCount = 0;
            while (literals.find()) {
                length += literalLength(literals.group(1));
                literalCount++;
            }
            int parts = expression.split("\\+").length;
            length += Math.max(0, parts - literalCount) * DYNAMIC_PART;
            if (length < 1 || length > SlashText.MAX_DESCRIPTION) {
                problems.add(file.getFileName() + ": about " + length + " characters");
            }
        }
        assertTrue(seen >= 60, "the scan found only " + seen + " command descriptions");
        assertTrue(problems.isEmpty(), String.join("\n", problems));
    }

    @Test
    void everyThemeDescriptionFitsTheSelectMenu() throws IOException {
        Path themes = resources().resolve("themes");
        int seen = 0;
        try (Stream<Path> s = Files.list(themes)) {
            for (Path file : s.filter(f -> f.toString().endsWith(".json")).sorted().toList()) {
                Matcher m = Pattern.compile("\"description\"\\s*:\\s*" + LIT).matcher(read(file));
                assertTrue(m.find(), file.getFileName() + " has no description");
                seen++;
                assertTrue(SlashText.fits(m.group(1)), file.getFileName() + ": " + literalLength(m.group(1)) + " characters");
            }
        }
        assertTrue(seen >= 7, "theme files: " + seen);
    }

    @Test
    void theNativeListIsExactlyTheClassesThatImplementSlashCapable() throws IOException {
        Set<String> found = new HashSet<>();
        Pattern implementsNative = Pattern.compile("class\\s+\\w+[^{]*\\bSlashCapable\\b");
        for (Path file : sources()) {
            String text = read(file);
            if (!implementsNative.matcher(text).find()) continue;
            Matcher name = NAME.matcher(text);
            assertTrue(name.find(), file.getFileName() + " implements SlashCapable but getName is not a literal");
            found.add(name.group(1));
        }
        assertEquals(SlashText.NATIVE_COMMANDS, found);
    }

    @Test
    void commandNamesInTheSourcesAreExactlyTheSpecsPlusTheNativeCommands() throws IOException {
        Set<String> names = new HashSet<>();
        for (Path file : sources()) {
            String text = read(file);
            if (!DESCRIPTION.matcher(text).find()) continue;
            Matcher m = NAME.matcher(text);
            if (m.find()) names.add(m.group(1));
        }
        // WelcomeCommand is one class built twice (its name is its kind); SlashSpecs registers both.
        names.add("welcome");
        names.add("goodbye");
        Set<String> declared = new HashSet<>(SlashSpecs.names());
        declared.addAll(SlashText.NATIVE_COMMANDS);
        assertEquals(declared, names);
        assertEquals(SlashSpecs.totalCommands(), names.size());
        assertFalse(names.isEmpty());
    }
}
