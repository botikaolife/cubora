package com.mcserver.discordbot.cross;

import com.mcserver.discordbot.settings.ModuleCatalog;
import com.mcserver.discordbot.settings.ModuleRegistry;
import com.mcserver.discordbot.settings.SettingDefinition;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The settings of one Discord server, as the launcher and the game show them. */
class GuildOptionsTest {

    private final ModuleRegistry registry = ModuleCatalog.defaults();
    private final List<GuildOptions.Group> groups = GuildOptions.groups(registry, List.of("tickets", "logs", "giveaways", "profiles"));

    private GuildOptions.Option option(String key) {
        return groups.stream().flatMap(g -> g.options().stream()).filter(o -> o.key().equals(key)).findFirst().orElseThrow(() -> new AssertionError(key));
    }

    @Test
    void keysAreUniqueAndEveryDefaultIsAllowed() {
        Set<String> keys = new HashSet<>();
        Set<String> ids = new HashSet<>();
        for (GuildOptions.Group g : groups) {
            assertTrue(ids.add(g.id()), g.id());
            if (g.module() != null) assertNotNull(registry.module(g.module()), g.module());
            for (GuildOptions.Option o : g.options()) {
                assertTrue(keys.add(o.key()), o.key());
                assertTrue(o.key().matches("[A-Za-z0-9._-]+"), o.key() + " can be typed in a command");
                if (!o.fallback().isEmpty()) assertNull(GuildOptions.read(o, o.fallback()).problem(), o.key());
                assertEquals(o.fallback(), GuildOptions.shown(o, null), o.key());
            }
        }
        for (String id : List.of("tickets", "logs", "giveaways", "profiles")) assertTrue(keys.contains("module." + id), id);
    }

    @Test
    void valuesAreCheckedAndEmptyMeansDefault() {
        for (GuildOptions.Group g : groups) for (GuildOptions.Option o : g.options()) assertEquals("", GuildOptions.read(o, "").value(), o.key());
        GuildOptions.Option stars = option("starboard.threshold");
        assertEquals("5", GuildOptions.read(stars, "5").value());
        assertNotNull(GuildOptions.read(stars, "0").problem());
        assertNotNull(GuildOptions.read(stars, "many").problem());
        assertEquals("true", GuildOptions.read(option("welcome.enabled"), "on").value());
        assertEquals("on", GuildOptions.shown(option("welcome.enabled"), "true"));
        assertNotNull(GuildOptions.read(option("welcome.enabled"), "maybe").problem());
        assertNotNull(GuildOptions.read(option("welcome.channel-id"), "general").problem());
        assertNull(GuildOptions.read(option("welcome.channel-id"), "123456789012345678").problem());
        assertNotNull(GuildOptions.read(option("welcome.picture-style"), "none of these").problem());
    }

    @Test
    void featuresThatDecideAboutRightsAreOnlyShownOnDiscord() {
        for (String id : SettingsOnDiscord.GUARDED) assertNotNull(registry.module(id), id);
        // Anything new that gives rights or runs commands has to be added on purpose.
        for (SettingDefinition d : registry.settings()) {
            if (d.key().matches(".*(permission|command|operator|console|token|key|webhook).*") && !SettingsOnDiscord.GUARDED.contains(d.moduleId())
                    && !SettingsOnDiscord.GUARDED_SETTINGS.contains(d.key())) {
                assertTrue(Set.of("arenas.commands").contains(d.key()), d.key() + " in " + d.moduleId());
            }
        }
        for (SettingDefinition d : registry.settings()) assertTrue(("mc:set:value:" + d.key() + ":zzzz").length() <= 100, d.key());
    }
}
