package com.mcserver.discordbot.setup;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/** Every theme file in {@code resources/themes}, with every answer {@code /setup} can get. A new theme file is tested by itself. */
class BlueprintTest {

    private static final Look CLASSIC = Look.parse("{\"id\":\"t\",\"name\":\"T\",\"emoji\":\"💬\",\"description\":\"d\",\"color\":\"#ffffff\"}");

    private static List<SetupChoices> everyAnswer(String look) {
        List<SetupChoices> all = new ArrayList<>();
        for (Blueprint.Audience a : Blueprint.Audience.values()) {
            for (Blueprint.Size s : Blueprint.Size.values()) {
                for (Set<String> uses : List.of(a.usualUses(), Set.<String>of(), Set.copyOf(Theme.FEATURES), Set.of("tickets"))) {
                    all.add(new SetupChoices(a, s, uses, look, Set.of(), Map.of()));
                }
            }
        }
        return all;
    }

    private static Set<String> keys(Theme theme) {
        return new CustomThemeEditor(theme).items().stream().map(CustomThemeEditor.Item::key).collect(Collectors.toSet());
    }

    private static Theme compose(Blueprint.Audience audience, Blueprint.Size size, String... uses) {
        return Blueprint.compose(new SetupChoices(audience, size, Set.of(uses), "t", Set.of(), Map.of()), CLASSIC);
    }

    @Test
    void everyShippedThemeBuildsWithEveryAnswer() {
        List<Look> looks = ThemeLoader.bundled();
        assertTrue(looks.size() >= 5, "the themes of resources/themes are found");
        assertEquals(SetupChoices.DEFAULT_LOOK, looks.get(0).id());
        assertEquals(looks.size(), looks.stream().map(Look::id).distinct().count());
        assertEquals(looks.size(), looks.stream().map(Look::name).distinct().count());
        for (Look look : looks) {
            for (SetupChoices choices : everyAnswer(look.id())) {
                Theme theme = Blueprint.compose(choices, look); // refuses two parts with one name
                Set<String> keys = keys(theme);
                theme.bindings().forEach((setting, key) -> {
                    assertTrue(Theme.BINDING_KEYS.contains(setting), setting);
                    assertTrue(keys.contains(key), look.id() + " points " + setting + " at " + key);
                });
                theme.roles().forEach(r -> assertTrue(Theme.SAFE_PERMISSIONS.containsAll(r.permissions()), r.key()));
                assertTrue(theme.roles().stream().anyMatch(Theme.RoleDef::staff));
                assertEquals(choices.uses().contains("bridge"), theme.bindings().containsKey("bridge-channel"));
                for (Theme.CategoryDef category : theme.categories()) {
                    assertTrue(category.name().length() <= 100, category.name());
                    for (Theme.ChannelDef channel : category.channels()) {
                        assertTrue(channel.name().length() <= 100 && !channel.name().contains(" ") || channel.kind() == Theme.Kind.VOICE, channel.name());
                        ThemeRules.requireChannelAccess(channel.key(), channel.access(), category.key(), category.access());
                    }
                }
            }
        }
    }

    @Test
    void theAnswersDecideWhatIsThere() {
        Set<String> friends = keys(compose(Blueprint.Audience.FRIENDS, Blueprint.Size.SMALL, "bridge", "voice", "media"));
        assertTrue(friends.containsAll(Set.of("welcome", "tutorial", "chat", "off-topic", "memes", "help", "announcements", "lounge", "logs", "moderator")));
        for (String key : List.of("rules", "tickets", "market", "staff-chat", "fan-art", "media", "coordinates")) assertFalse(friends.contains(key), key);
        Set<String> big = keys(compose(Blueprint.Audience.COMMUNITY, Blueprint.Size.LARGE, "tickets", "market"));
        assertTrue(big.containsAll(Set.of("moderator", "helper", "rules", "tickets", "market", "staff-chat", "mod-logs")));
        for (String key : List.of("lounge", "fan-art", "suggestions")) assertFalse(big.contains(key), key);
        assertTrue(keys(compose(Blueprint.Audience.FANS, Blueprint.Size.SMALL)).containsAll(Set.of("new-videos", "fan-art")));
    }

    @Test
    void theModerationLogFallsBackToTheOneLogOfASmallServer() {
        assertEquals("logs", compose(Blueprint.Audience.FRIENDS, Blueprint.Size.SMALL).bindings().get("log-channel"));
        assertEquals("mod-logs", compose(Blueprint.Audience.COMMUNITY, Blueprint.Size.MEDIUM).bindings().get("log-channel"));
        assertEquals("support", compose(Blueprint.Audience.FRIENDS, Blueprint.Size.SMALL, "tickets").bindings().get("ticket-category"));
    }

    @Test
    void thereIsOneChatForDiscordAndMinecraft() {
        Theme theme = compose(Blueprint.Audience.COMMUNITY, Blueprint.Size.LARGE, "bridge");
        assertEquals("chat", theme.bindings().get("bridge-channel"));
        assertTrue(theme.categories().stream().flatMap(c -> c.channels().stream()).noneMatch(c -> c.name().contains("minecraft-chat")));
        assertEquals("💬」general", theme.categories().stream().flatMap(c -> c.channels().stream())
                .filter(c -> c.key().equals("chat")).findFirst().orElseThrow().name());
    }

    @Test
    void theDefaultIsTheOwnersOwnStyleAndEveryThemeIsShownByItsGeneralChannel() {
        List<Look> looks = ThemeLoader.bundled();
        assertEquals("⨠「💬」general", Blueprint.sample(looks.get(0)));
        assertEquals(looks.size(), looks.stream().map(Blueprint::sample).distinct().count());
        for (Look look : looks) assertTrue(Blueprint.sample(look).endsWith("general"), look.id());
    }

    @Test
    void aServerBuiltWithAThemeThatIsGoneGetsTheDefault() {
        ThemeLoader.Library library = new ThemeLoader.Library(ThemeLoader.bundled(), List.of());
        assertEquals("classic", library.look("cozy").id());
        assertEquals(null, library.look("never-was"));
    }

    private static String refused(String extra) {
        String json = "{\"id\":\"x\",\"name\":\"X\",\"emoji\":\"x\",\"description\":\"d\",\"color\":\"#000000\"" + extra + "}";
        return assertThrows(IllegalArgumentException.class, () -> Look.parse(json)).getMessage();
    }

    @Test
    void aBadThemeFileIsRefusedWithTheReason() {
        assertTrue(refused(",\"text\":\"{emoji}\"").contains("{name}"));
        assertTrue(refused(",\"text\":\"[{emoji}] {name}\"").contains("Discord removes"));
        assertTrue(refused(",\"emojis\":{\"genral\":\"x\"}").contains("no part called genral"));
        assertTrue(refused(",\"colors\":{\"chat\":\"#ffffff\"}").contains("no part called chat"));
        assertTrue(refused(",\"permissions\":[]").contains("unknown setting permissions"));
        assertThrows(IllegalArgumentException.class, () -> Look.parse("{\"id\":\"Not Ok\"}"));
    }

    // --- the saved answers ---------------------------------------------------------------------------

    @Test
    void answersSurviveBeingStored() {
        SetupChoices choices = new SetupChoices(Blueprint.Audience.FANS, Blueprint.Size.LARGE, Set.of("voice", "market"), "cozy",
                Set.of("afk"), Map.of("chat", "☕・a=b"));
        assertEquals(choices, SetupChoices.decode(choices.encode()));
        SetupChoices bare = new SetupChoices(Blueprint.Audience.FRIENDS, Blueprint.Size.SMALL, Set.of(), "clean", Set.of(), Map.of());
        assertEquals(bare, SetupChoices.decode(bare.encode()));
        assertEquals(null, SetupChoices.decode(null));
        assertEquals(null, SetupChoices.decode("garbage"));
    }

    @Test
    void anotherAudienceBringsItsUsualPartsAndTheSameOneKeepsYours() {
        SetupChoices mine = SetupChoices.usual(Blueprint.Audience.FRIENDS, Blueprint.Size.SMALL).withUses(Set.of("market"));
        assertEquals(Set.of("market"), mine.withAudience(Blueprint.Audience.FRIENDS).uses());
        assertEquals(Blueprint.Audience.FANS.usualUses(), mine.withAudience(Blueprint.Audience.FANS).uses());
    }

    @Test
    void editsOfPartsThisServerDoesNotHaveAreKeptForLater() {
        SetupChoices big = new SetupChoices(Blueprint.Audience.COMMUNITY, Blueprint.Size.LARGE, Set.of("voice"), "t",
                Set.of("adventure"), Map.of("helper", "Guide", "chat", "talk"));
        SetupChoices small = big.withSize(Blueprint.Size.SMALL);
        Theme base = Blueprint.compose(small, CLASSIC);
        assertEquals("t", small.apply(base).id());
        CustomThemeEditor editor = new CustomThemeEditor(base, small.editsFor(base));
        editor.rename("chat", "hello");
        SetupChoices edited = small.withEdits(base, editor.toCustomTheme());
        assertEquals(Map.of("helper", "Guide", "chat", "hello"), edited.renames());
        assertEquals(Set.of("adventure"), edited.removed());
        editor.reset();
        assertEquals(Map.of("helper", "Guide"), small.withEdits(base, editor.toCustomTheme()).renames());
        assertEquals(new HashSet<>(List.of("adventure")), edited.withSize(Blueprint.Size.LARGE).removed());
    }
}
