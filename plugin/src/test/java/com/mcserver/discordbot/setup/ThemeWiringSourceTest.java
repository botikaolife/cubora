package com.mcserver.discordbot.setup;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/** Reads the sources (no JDA needed): the id {@code custom} stays reserved and the wizard resolves themes per server. */
class ThemeWiringSourceTest {

    private static String read(String name) throws IOException {
        for (String root : new String[] {"src/main/java", "plugin/src/main/java"}) {
            Path p = Path.of(root, "com/mcserver/discordbot/setup", name);
            if (Files.exists(p)) return Files.readString(p);
        }
        throw new IOException("source not found: " + name);
    }

    @Test
    void themeLoaderRefusesTheReservedId() throws IOException {
        String src = read("ThemeLoader.java");
        assertTrue(src.contains("id.equals(CustomTheme.ID)"));
        assertTrue(src.indexOf("id.equals(CustomTheme.ID)") < src.indexOf("String name = root.getString"));
    }

    @Test
    void wizardResolvesThemesThroughTheService() throws IOException {
        String src = read("SetupCommand.java");
        assertFalse(src.contains("private Theme theme("), "the id-only lookup cannot see a saved layout");
        assertTrue(src.contains("service.resolveTheme(guild.getId(), session.themeId, themes.get())"));
        assertTrue(src.contains("resolved.problem()"));
    }

    @Test
    void serviceUsesTheSavedLayoutOfTheSameServer() throws IOException {
        String src = read("SetupService.java");
        assertTrue(src.contains("ThemeResolver.resolve(themeId, shipped, customThemes.raw(guildId))"));
    }
}
