package com.mcserver.discordbot.setup;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Owner-made layout files: what is refused, and why. */
class SetupTest {

    @Test
    void dangerousPermissionsAreRefused() {
        String json = "{\"id\":\"bad\",\"roles\":[{\"key\":\"boss\",\"name\":\"Boss\",\"permissions\":[\"ADMINISTRATOR\"]}]}";
        assertThrows(IllegalArgumentException.class, () -> ThemeLoader.parse(json));
    }

    @Test
    void badThemesAreRejectedWithAReason() {
        assertThrows(IllegalArgumentException.class, () -> ThemeLoader.parse("{\"id\":\"Bad Id!\"}"));
        assertThrows(IllegalArgumentException.class, () -> ThemeLoader.parse(
                "{\"id\":\"x\",\"roles\":[{\"key\":\"a\"},{\"key\":\"a\"}]}"));
        assertThrows(IllegalArgumentException.class, () -> ThemeLoader.parse(
                "{\"id\":\"x\",\"bindings\":{\"welcome-channel\":\"nope\"}}"));
        assertThrows(IllegalArgumentException.class, () -> ThemeLoader.parse(
                "{\"id\":\"x\",\"bindings\":{\"launch-missiles\":\"a\"},\"roles\":[{\"key\":\"a\"}]}"));
    }

    @Test
    void themesTheBuilderCouldNotFollowAreRejectedWithTheReason() {
        // the same channel name in two categories would be planned twice and built once
        IllegalArgumentException twice = assertThrows(IllegalArgumentException.class, () -> ThemeLoader.parse(
                "{\"id\":\"x\",\"categories\":[{\"key\":\"a\",\"name\":\"ONE\",\"channels\":[{\"key\":\"c1\",\"name\":\"chat\"}]},"
                        + "{\"key\":\"b\",\"name\":\"TWO\",\"channels\":[{\"key\":\"c2\",\"name\":\"Chat\"}]}]}"));
        assertTrue(twice.getMessage().contains("two text channels are called chat (in ONE and TWO)"), twice.getMessage());
        // a public channel in a staff category would stay staff-only
        IllegalArgumentException open = assertThrows(IllegalArgumentException.class, () -> ThemeLoader.parse(
                "{\"id\":\"x\",\"categories\":[{\"key\":\"a\",\"access\":\"staff\",\"channels\":[{\"key\":\"c1\",\"access\":\"public\"}]}]}"));
        assertTrue(open.getMessage().contains("channel c1 is more open than its category a"), open.getMessage());
        assertThrows(IllegalArgumentException.class, () -> ThemeLoader.parse(
                "{\"id\":\"x\",\"roles\":[{\"key\":\"a\",\"name\":\"Admin\"},{\"key\":\"b\",\"name\":\"admin\"}]}"));
    }

    @Test
    void channelNamesAreDiscordStyle() {
        Theme t = ThemeLoader.parse("{\"id\":\"n\",\"categories\":[{\"key\":\"c\",\"name\":\"C\",\"channels\":"
                + "[{\"key\":\"x\",\"name\":\"My Cool Channel\"},{\"key\":\"v\",\"name\":\"Big Room\",\"type\":\"voice\"}]}]}");
        List<Theme.ChannelDef> channels = t.categories().get(0).channels();
        assertEquals("my-cool-channel", channels.get(0).name());
        assertEquals("Big Room", channels.get(1).name());
        assertEquals("voice", channels.get(1).feature());
    }
}
