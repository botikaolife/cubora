package com.mcserver.discordbot.setup;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class SetupTest {

    private static Theme bundled(String id) {
        return ThemeLoader.loadBundled(SetupTest.class.getClassLoader(), id);
    }

    private static final SetupPlanner.Existing NOTHING = new SetupPlanner.Existing() {
        @Override public boolean role(String name) { return false; }
        @Override public boolean category(String name) { return false; }
        @Override public boolean channel(Theme.Kind kind, String name, String categoryName) { return false; }
    };

    @Test
    void everyBundledThemeParsesAndIsConsistent() {
        for (String id : ThemeLoader.BUNDLED) {
            Theme theme = bundled(id);
            assertEquals(id, theme.id());
            assertFalse(theme.roles().isEmpty(), id);
            Set<String> keys = new HashSet<>();
            theme.roles().forEach(r -> assertTrue(keys.add(r.key()), id + " repeats " + r.key()));
            theme.categories().forEach(c -> {
                assertTrue(keys.add(c.key()), id + " repeats " + c.key());
                c.channels().forEach(ch -> assertTrue(keys.add(ch.key()), id + " repeats " + ch.key()));
            });
            theme.bindings().values().forEach(ref -> assertTrue(keys.contains(ref), id + " binds unknown " + ref));
            theme.roles().forEach(r -> assertTrue(Theme.SAFE_PERMISSIONS.containsAll(r.permissions()), id + " role " + r.key()));
        }
    }

    @Test
    void fourMainThemesHaveTheirSignatureChannels() {
        assertTrue(names(bundled("survival")).contains("minecraft-chat"));
        assertTrue(names(bundled("creative")).contains("project-showcase"));
        assertTrue(names(bundled("pvp")).contains("faction-recruitment"));
        assertTrue(names(bundled("community")).contains("polls"));
    }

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
    void disablingAFeatureRemovesItsChannelsAndBindings() {
        Theme survival = bundled("survival");
        SetupPlanner.Plan all = SetupPlanner.plan(survival, Set.copyOf(Theme.FEATURES), NOTHING);
        assertTrue(all.has("minecraft-chat"));
        assertTrue(all.bindings().containsKey("bridge-channel"));
        assertTrue(all.has("voice"));

        SetupPlanner.Plan trimmed = SetupPlanner.plan(survival, Set.of("tickets", "suggestions"), NOTHING);
        assertFalse(trimmed.has("minecraft-chat"));
        assertFalse(trimmed.bindings().containsKey("bridge-channel"));
        assertFalse(trimmed.has("voice"), "an empty voice category is not created");
        assertTrue(trimmed.has("tickets"));
    }

    @Test
    void existingThingsAreReusedNotRecreated() {
        SetupPlanner.Existing hasRoleAndWelcome = new SetupPlanner.Existing() {
            @Override public boolean role(String name) { return name.equals("Moderator"); }
            @Override public boolean category(String name) { return name.equals("INFORMATION"); }
            @Override public boolean channel(Theme.Kind kind, String name, String cat) { return name.equals("welcome"); }
        };
        SetupPlanner.Plan plan = SetupPlanner.plan(bundled("survival"), Set.copyOf(Theme.FEATURES), hasRoleAndWelcome);
        assertEquals(3, plan.reused());
        assertTrue(plan.items().stream().filter(i -> i.key().equals("moderator")).allMatch(SetupPlanner.Item::exists));
        assertTrue(plan.toCreate() > 10);
        assertTrue(SetupPlanner.preview(plan, 3000).contains("♻️"));
    }

    @Test
    void previewIsTruncatedToTheLimit() {
        SetupPlanner.Plan plan = SetupPlanner.plan(bundled("community"), Set.copyOf(Theme.FEATURES), NOTHING);
        assertTrue(SetupPlanner.preview(plan, 200).length() <= 200);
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

    private static Set<String> names(Theme theme) {
        Set<String> names = new HashSet<>();
        theme.categories().forEach(c -> c.channels().forEach(ch -> names.add(ch.name())));
        return names;
    }
}
