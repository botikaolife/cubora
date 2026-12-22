package com.mcserver.discordbot.game.custom;

import org.bukkit.configuration.ConfigurationSection;

import java.io.File;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;

/** Ready-made rules, commands and menus from {@code custom/templates.yml}, which owners can add to. */
public final class Templates {

    private final Map<String, CustomFile<String>> files = new LinkedHashMap<>();

    public Templates(File file, Consumer<String> warn) {
        // An entry is only read when it is used, so here just its description counts.
        for (String kind : new String[] {"rules", "commands", "menus", "bundles"}) files.put(kind, new CustomFile<>(file, kind, (id, s) -> s.getString("about", ""), warn));
    }

    public void reload() {
        files.values().forEach(CustomFile::reload);
    }

    /** Names and what they are for. */
    Map<String, String> list(String kind) {
        return files.get(kind).all();
    }

    Map<String, Object> values(String kind, String id) {
        try {
            return files.get(kind).values(id);
        } catch (IllegalArgumentException e) {
            return null; // the file is broken; reading it already said so in the console
        }
    }

    void save(String kind, String id, Map<String, Object> values) {
        files.get(kind).edit(id, true, (ConfigurationSection s) -> {
            CustomFile.fill(s, values);
            s.set("about", "Yours");
        }, (a, b) -> { });
    }
}
