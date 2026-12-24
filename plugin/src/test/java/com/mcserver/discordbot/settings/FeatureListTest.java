package com.mcserver.discordbot.settings;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The menus of the game and of Discord show every feature once, in the launcher's words. */
class FeatureListTest {

    @Test
    void everyFeatureIsInOneCategoryThatFitsADiscordMenu() {
        ModuleRegistry registry = ModuleCatalog.defaults();
        List<FeatureList.Category> categories = FeatureList.categories(registry);
        List<String> shown = categories.stream().flatMap(c -> c.features().stream()).map(FeatureList.Feature::id).sorted().toList();
        assertEquals(registry.modules().stream().map(ModuleDefinition::id).sorted().toList(), shown);
        assertTrue(categories.size() <= 25);
        for (FeatureList.Category c : categories) assertTrue(c.features().size() <= 25, c.id());
        assertEquals(List.of("worlds"), categories.get(categories.size() - 1).features().stream().map(FeatureList.Feature::id).toList(), "a new feature belongs in feature-categories.json");
    }

    @Test
    void wordsComeFromTheList() {
        assertEquals("Homes", FeatureList.of(ModuleCatalog.defaults().module("homes")).name());
    }
}
