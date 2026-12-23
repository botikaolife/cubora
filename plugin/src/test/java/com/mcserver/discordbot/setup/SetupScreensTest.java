package com.mcserver.discordbot.setup;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import net.dv8tion.jda.api.components.buttons.Button;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Draws every screen with the real Discord library, which refuses texts, menus and rows Discord would refuse. */
class SetupScreensTest {

    private static final ThemeLoader.Library LIBRARY = new ThemeLoader.Library(ThemeLoader.bundled(), List.of());
    private final SetupScreens screens = new SetupScreens(LIBRARY);

    private static SetupRunner.Draft draft(SetupChoices choices, SetupPlanner.Existing existing, List<String> missing) {
        SetupPlanner.Plan plan = SetupPlanner.plan(LIBRARY.theme(choices), Set.copyOf(Theme.FEATURES), existing);
        SetupPreflight.Facts facts = new SetupPreflight.Facts(5, 5, item -> 0, Set.of());
        return new SetupRunner.Draft(plan, SetupPreflight.check(plan, facts), missing, false);
    }

    private static List<Button> buttons(SetupScreens.Screen screen) {
        return screen.rows().stream().flatMap(r -> r.getButtons().stream()).toList();
    }

    private static Button button(SetupScreens.Screen screen, String label) {
        return buttons(screen).stream().filter(b -> b.getLabel().equals(label)).findFirst().orElseThrow();
    }

    @Test
    void everyScreenOfEveryThemeAndAnswerIsAcceptable() {
        for (Look look : LIBRARY.looks()) {
            for (Blueprint.Audience audience : Blueprint.Audience.values()) {
                for (Blueprint.Size size : Blueprint.Size.values()) {
                    SetupChoices choices = SetupChoices.usual(audience, size).withLook(look.id()).withUses(Theme.FEATURES);
                    SetupSession s = new SetupSession("abc", "1", choices);
                    s.editor = new CustomThemeEditor(LIBRARY.base(choices));
                    for (SetupSession.Step step : SetupSession.Step.values()) {
                        s.step = step;
                        SetupScreens.Screen screen = screens.draw(s, draft(choices, (type, key, name) -> null, List.of()));
                        assertTrue(screen.embed().getLength() <= 6000, step + " " + screen.embed().getLength());
                        assertTrue(screen.rows().size() <= 5);
                        List<String> ids = buttons(screen).stream().map(Button::getCustomId).toList();
                        assertEquals(ids.size(), Set.copyOf(ids).size(), step + " repeats a button");
                    }
                    for (CustomThemeEditor.Item section : s.editor.sections()) {
                        s.section = section.key();
                        s.selected = s.editor.itemsIn(s.section).get(0).key();
                        screens.draw(s, null);
                    }
                }
            }
        }
    }

    @Test
    void theThemeListShowsHowEveryThemeWritesAChannel() {
        SetupSession s = new SetupSession("abc", "1", null);
        s.step = SetupSession.Step.LOOK;
        String text = screens.draw(s, null).embed().getDescription();
        for (Look look : LIBRARY.looks()) assertTrue(text.contains(look.name()), look.name());
        assertTrue(text.contains("`💬」general`"));
    }

    @Test
    void buildIsOffWhileSomethingIsMissing() {
        SetupChoices choices = SetupChoices.usual(Blueprint.Audience.FRIENDS, Blueprint.Size.SMALL);
        SetupSession s = new SetupSession("abc", "1", choices);
        assertFalse(button(screens.draw(s, draft(choices, (t, k, n) -> null, List.of())), "Build it").isDisabled());
        SetupScreens.Screen off = screens.draw(s, draft(choices, (t, k, n) -> null, List.of("Manage Roles")));
        assertTrue(button(off, "Build it").isDisabled());
        assertTrue(off.embed().getFields().stream().anyMatch(f -> f.getValue().contains("Manage Roles")));
    }

    @Test
    void theFirstRunAsksInOrderAndALaterOneOpensOnThePreview() {
        SetupSession first = new SetupSession("abc", "1", null);
        assertEquals(SetupSession.Step.WHO, first.step);
        first.answered(first.choices.withAudience(Blueprint.Audience.FANS), SetupSession.Step.SIZE);
        assertEquals(SetupSession.Step.SIZE, first.step);
        SetupSession later = new SetupSession("abc", "1", first.choices);
        assertEquals(SetupSession.Step.REVIEW, later.step);
        later.step = SetupSession.Step.WHO;
        later.answered(later.choices, SetupSession.Step.SIZE);
        assertEquals(SetupSession.Step.REVIEW, later.step);
    }

    /** Reads the source: a button that is drawn but not handled would do nothing when pressed. */
    @Test
    void everyActionThatIsDrawnIsHandled() throws Exception {
        Path root = Path.of("src/main/java/com/mcserver/discordbot/setup");
        String command = Files.readString(root.resolve("SetupCommand.java"));
        Set<String> drawn = new java.util.HashSet<>();
        for (SetupSession.Step step : SetupSession.Step.values()) {
            for (boolean seen : new boolean[] {false, true}) {
                SetupChoices choices = SetupChoices.usual(Blueprint.Audience.FRIENDS, Blueprint.Size.SMALL);
                SetupSession s = new SetupSession("abc", "1", seen ? choices : null);
                s.step = step;
                s.editor = new CustomThemeEditor(LIBRARY.base(choices));
                SetupPlanner.Existing found = (t, k, n) -> new SetupPlanner.Match("1", n, false);
                buttons(screens.draw(s, draft(choices, found, List.of()))).forEach(b -> drawn.add(b.getCustomId().split(":", 3)[2]));
            }
        }
        assertTrue(drawn.contains("build") && drawn.contains("who.friends") && drawn.contains("restyle"));
        for (String action : drawn) assertTrue(command.contains("\"" + action + "\""), action + " has no handler");
    }

    @Test
    void ownFilesAreAddedAndOldCopiesAndBrokenOnesAreNot(@TempDir Path dir) throws Exception {
        String head = "\"name\":\"N\",\"emoji\":\"x\",\"description\":\"d\",\"color\":\"#010203\"";
        Files.writeString(dir.resolve("a.json"), "{\"id\":\"mine\"," + head + "}");
        Files.writeString(dir.resolve("b.json"), "{\"id\":\"cozy\"," + head + "}");
        Files.writeString(dir.resolve("c.json"), "{\"id\":\"layout\",\"name\":\"L\",\"roles\":[{\"key\":\"a\",\"staff\":true}]}");
        Files.writeString(dir.resolve("d.json"), "{oops");
        List<String> warnings = new ArrayList<>();
        ThemeLoader.Library library = ThemeLoader.load(dir.toFile(), warnings::add);
        assertEquals(LIBRARY.looks().size() + 1, library.looks().size());
        assertEquals("N", library.look("cozy").name());
        assertEquals(List.of("layout"), library.layouts().stream().map(Theme::id).collect(Collectors.toList()));
        assertEquals(1, warnings.size());
        assertTrue(warnings.get(0).contains("d.json"));
        SetupSession s = new SetupSession("abc", "1", SetupChoices.usual(Blueprint.Audience.FRIENDS, Blueprint.Size.SMALL).withLook("layout"));
        SetupPlanner.Plan plan = SetupPlanner.plan(library.theme(s.choices), Set.copyOf(Theme.FEATURES), (t, k, n) -> null);
        new SetupScreens(library).draw(s, new SetupRunner.Draft(plan, new SetupPreflight.Result(List.of(), List.of()), List.of(), false));
    }
}
