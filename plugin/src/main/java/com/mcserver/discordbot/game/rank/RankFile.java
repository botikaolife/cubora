package com.mcserver.discordbot.game.rank;

import org.yaml.snakeyaml.DumperOptions;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import org.yaml.snakeyaml.representer.Representer;

import java.util.Map;
import java.util.function.Consumer;

/**
 * Reads the text of {@code ranks.yml}. Pure (snakeyaml only, no Bukkit), so the whole path from file text to
 * {@link RankSet} is unit tested. Plain YAML maps go straight into {@link RankSet#parse}, so no
 * {@code ConfigurationSection} conversion is needed.
 *
 * <p>Two kinds of problem, handled differently on purpose:
 * <ul>
 *   <li>The file cannot be read at all (YAML syntax error, a repeated key, a top level that is not a map):
 *       {@link IllegalArgumentException}. The caller keeps the ranks it already has.</li>
 *   <li>One rank is wrong: that rank is skipped and reported through {@code warn}; the others load.</li>
 * </ul>
 * An empty file, or one with no {@code ranks:} entries, is valid and gives {@link RankSet#EMPTY}.
 */
public final class RankFile {

    private RankFile() { }

    public static RankSet parse(String text, Consumer<String> warn) {
        Object root;
        try {
            LoaderOptions options = new LoaderOptions();
            options.setAllowDuplicateKeys(false); // a repeated key would silently drop the first value
            // The four-argument form is the one that passes the options to the parser as well as the constructor.
            DumperOptions dumper = new DumperOptions();
            root = new Yaml(new SafeConstructor(options), new Representer(dumper), dumper, options).load(text);
        } catch (RuntimeException e) {
            throw new IllegalArgumentException(firstLines(e.getMessage()), e);
        }
        if (root == null) return RankSet.EMPTY;
        if (!(root instanceof Map<?, ?> map)) {
            throw new IllegalArgumentException("the file must start with 'ranks:'");
        }
        for (Object key : map.keySet()) {
            if (!"ranks".equals(key)) {
                warn.accept("ranks.yml: unknown top-level key '" + key + "' is ignored (the only key is 'ranks')");
            }
        }
        return RankSet.parse(map.get("ranks"), warn);
    }

    private static String firstLines(String message) {
        if (message == null || message.isBlank()) return "not valid YAML";
        String[] lines = message.strip().split("\\R");
        return lines.length <= 2 ? String.join(" ", lines) : lines[0] + " " + lines[1].strip();
    }
}
