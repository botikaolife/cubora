package com.mcserver.discordbot.settings;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The launcher shows these features before a server exists to ask, so its own list has to fit the modules. */
class LauncherCategoriesTest {

    private static final Path LIST = Path.of("..", "launcher", "src", "main", "core", "feature-categories.json");

    @Test
    void theLaunchersFeaturesExistWithTheSameNeedsAndConflicts() throws Exception {
        ModuleRegistry registry = ModuleCatalog.defaults();
        Set<String> seen = new HashSet<>();
        try (Reader in = Files.newBufferedReader(LIST)) {
            for (JsonElement category : JsonParser.parseReader(in).getAsJsonArray()) {
                for (JsonElement one : category.getAsJsonObject().getAsJsonArray("features")) {
                    JsonObject feature = one.getAsJsonObject();
                    String id = feature.get("id").getAsString();
                    assertTrue(seen.add(id), id + " is listed twice");
                    assertNotNull(registry.module(id), id + " is not a module");
                    assertEquals(new TreeSet<>(registry.requirements(id)), names(feature, "needs"), id + " needs");
                    assertEquals(new TreeSet<>(registry.conflicts(id)), names(feature, "clashes"), id + " clashes");
                }
            }
        }
    }

    private static Set<String> names(JsonObject feature, String key) {
        Set<String> out = new TreeSet<>();
        JsonArray list = feature.getAsJsonArray(key);
        if (list != null) list.forEach(name -> out.add(name.getAsString()));
        return out;
    }
}
