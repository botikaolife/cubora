package com.mcserver.discordbot.settings;

import net.dv8tion.jda.api.utils.data.DataArray;
import net.dv8tion.jda.api.utils.data.DataObject;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

/**
 * The features in plain words and in categories, for the menus in the game and on Discord. It is the launcher's own
 * file ({@code launcher/src/main/core/feature-categories.json}), so a feature has the same name and place everywhere.
 */
public final class FeatureList {

    public record Feature(String id, String name, String text) { }

    public record Category(String id, String name, String text, List<Feature> features) { }

    private static final String FILE = "/feature-categories.json";
    private static final FeatureList LIST = read();

    private final List<Category> categories;
    private final Map<String, Feature> byId = new LinkedHashMap<>();

    private FeatureList(List<Category> categories) {
        this.categories = List.copyOf(categories);
        for (Category c : categories) for (Feature f : c.features()) byId.put(f.id(), f);
    }

    private static FeatureList read() {
        try (InputStream in = FeatureList.class.getResourceAsStream(FILE)) {
            if (in == null) throw new IllegalStateException(FILE + " is missing from the plugin");
            DataArray all = DataArray.fromJson(in);
            List<Category> out = new ArrayList<>();
            for (int i = 0; i < all.length(); i++) {
                DataObject c = all.getObject(i);
                DataArray features = c.getArray("features");
                out.add(new Category(c.getString("id"), c.getString("name"), c.getString("text"), IntStream.range(0, features.length()).mapToObj(features::getObject)
                        .map(f -> new Feature(f.getString("id"), f.getString("name"), f.getString("text"))).toList()));
            }
            return new FeatureList(out);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The categories in order. What the list does not know comes last, in a category of its own. */
    public static List<Category> categories(ModuleRegistry registry) {
        List<Category> out = new ArrayList<>(LIST.categories);
        List<Feature> rest = registry.modules().stream().filter(m -> !LIST.byId.containsKey(m.id())).map(m -> new Feature(m.id(), m.displayName(), m.description())).toList();
        if (!rest.isEmpty()) out.add(new Category("other", "Others", "Everything else.", rest));
        return out;
    }

    public static Feature of(ModuleDefinition module) {
        Feature known = LIST.byId.get(module.id());
        return known != null ? known : new Feature(module.id(), module.displayName(), module.description());
    }
}
