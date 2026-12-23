package com.mcserver.discordbot.setup;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ThemeResolverTest {

    private static Theme theme(String id, String... channels) {
        List<Theme.ChannelDef> defs = new java.util.ArrayList<>();
        for (String c : channels) defs.add(new Theme.ChannelDef(c, c, Theme.Kind.TEXT, "", Theme.Access.PUBLIC, ""));
        return new Theme(id, id, "d",
                List.of(new Theme.RoleDef("admin", "Admin", 1, true, true, List.of())),
                List.of(new Theme.CategoryDef("main", "MAIN", Theme.Access.PUBLIC, "", defs)), Map.of());
    }

    private static final Theme SURVIVAL = theme("survival", "welcome", "general");
    private static final List<Theme> SHIPPED = List.of(SURVIVAL, theme("pvp", "arena"));

    private static String saved(String base, Set<String> removed, Map<String, String> renames) {
        return new CustomTheme(base, removed, renames).encode();
    }

    @Test
    void shippedThemeIsFoundById() {
        ThemeResolver r = ThemeResolver.resolve("survival", SHIPPED, null);
        assertSame(SURVIVAL, r.theme());
        assertNull(r.problem());
    }

    @Test
    void shippedThemeIgnoresASavedLayout() {
        ThemeResolver r = ThemeResolver.resolve("pvp", SHIPPED, saved("survival", Set.of("general"), Map.of()));
        assertEquals("pvp", r.theme().id());
    }

    @Test
    void unknownOrMissingIdIsReported() {
        assertEquals("That theme doesn't exist any more.", ThemeResolver.resolve("gone", SHIPPED, null).problem());
        assertEquals("No theme was chosen.", ThemeResolver.resolve(null, SHIPPED, null).problem());
        assertEquals("No theme was chosen.", ThemeResolver.resolve(" ", SHIPPED, null).problem());
    }

    @Test
    void customIdBuildsFromTheSavedLayoutAndItsBase() {
        ThemeResolver r = ThemeResolver.resolve("custom", SHIPPED, saved("survival", Set.of("general"), Map.of("welcome", "Hello")));
        assertNull(r.problem());
        assertEquals("custom", r.theme().id());
        List<Theme.ChannelDef> channels = r.theme().categories().get(0).channels();
        assertEquals(1, channels.size());
        assertEquals("hello", channels.get(0).name());
    }

    @Test
    void customWithNothingSavedIsReported() {
        ThemeResolver r = ThemeResolver.resolve("custom", SHIPPED, null);
        assertNull(r.theme());
        assertEquals("This server has no saved custom layout.", r.problem());
    }

    @Test
    void damagedSavedTextIsReportedNotGuessed() {
        ThemeResolver r = ThemeResolver.resolve("custom", SHIPPED, "base=survival\nnonsense");
        assertNull(r.theme());
        assertTrue(r.problem().startsWith("The saved custom layout is damaged: bad custom theme line: nonsense"), r.problem());
    }

    @Test
    void missingBaseIsNamed() {
        ThemeResolver r = ThemeResolver.resolve("custom", List.of(SHIPPED.get(1)), saved("survival", Set.of(), Map.of()));
        assertNull(r.theme());
        assertEquals("The saved custom layout is based on the survival theme, which is not installed any more.", r.problem());
    }

    @Test
    void changedBaseIsReportedWithTheReason() {
        // the owner edited survival.json and removed the "general" channel the layout renames
        List<Theme> edited = List.of(theme("survival", "welcome"));
        ThemeResolver r = ThemeResolver.resolve("custom", edited, saved("survival", Set.of(), Map.of("general", "Chat")));
        assertNull(r.theme());
        assertEquals("The saved custom layout no longer fits the survival theme: the survival theme has no general.", r.problem());
    }

    @Test
    void aShippedThemeCalledCustomIsNeverUsed() {
        List<Theme> sneaky = List.of(theme("custom", "x"), SURVIVAL);
        assertNull(ThemeResolver.resolve("custom", sneaky, null).theme());
        // and it cannot be the base of a saved layout either
        ThemeResolver r = ThemeResolver.resolve("custom", sneaky, "base=custom");
        assertNull(r.theme());
        assertNotNull(r.problem());
    }

    @Test
    void layoutRefusedByTheModelIsReportedAsNoLongerFitting() {
        // removing the only staff role is refused by CustomTheme.apply
        ThemeResolver r = ThemeResolver.resolve("custom", SHIPPED, saved("survival", Set.of("admin"), Map.of()));
        assertNull(r.theme());
        assertEquals("The saved custom layout no longer fits the survival theme: keep at least one staff role.", r.problem());
    }
}
