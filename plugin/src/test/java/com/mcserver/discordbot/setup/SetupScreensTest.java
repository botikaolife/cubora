package com.mcserver.discordbot.setup;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import net.dv8tion.jda.api.components.buttons.Button;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Draws every screen with the real Discord library, which refuses texts, menus and rows Discord would refuse. */
class SetupScreensTest {

    private static final ThemeLoader.Library LIBRARY = new ThemeLoader.Library(ThemeLoader.bundled(), List.of());
    private static final List<OldThings.Old> OLD = List.of(new OldThings.Old("7", "text", "old-`news`"), new OldThings.Old("8", "role", "Old"));
    private final SetupScreens screens = new SetupScreens(LIBRARY);

    private static SetupRunner.Draft draft(SetupChoices choices, SetupPlanner.Existing existing, List<String> missing) {
        SetupPlanner.Plan plan = SetupPlanner.plan(LIBRARY.theme(choices), Set.copyOf(Theme.FEATURES), existing);
        SetupPreflight.Facts facts = new SetupPreflight.Facts(5, 5, item -> 0, Set.of());
        return new SetupRunner.Draft(plan, SetupPreflight.check(plan, facts), missing, false, OLD);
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
                    s.listed = OLD;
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
        for (Look look : LIBRARY.looks()) assertTrue(text.contains("`" + Blueprint.sample(look) + "`"), look.name());
    }

    @Test
    void onlyWhatIsInTheListCanBeDeleted() {
        List<OldThings.Old> many = new ArrayList<>();
        for (int i = 0; i < 500; i++) many.add(new OldThings.Old("" + i, "text", "a-channel-with-a-long-name-" + i));
        SetupSession s = new SetupSession("abc", "1", null);
        s.step = SetupSession.Step.OLD;
        s.listed = OldThings.fitting(many, 3500);
        s.oldTotal = many.size();
        assertTrue(s.listed.size() > 50 && s.listed.size() < 500);
        SetupScreens.Screen screen = screens.draw(s, null);
        String text = screen.embed().getDescription();
        for (OldThings.Old one : s.listed) assertTrue(text.contains("`#" + one.name() + "`"));
        assertTrue(text.contains((500 - s.listed.size()) + " more do not fit here and will stay"));
        assertFalse(button(screen, "Delete these " + s.listed.size() + " and build").isDisabled());
        assertTrue(s.order().delete().isEmpty(), "nothing is agreed to before the button is pressed");
        assertEquals("`#old-'news'`\n", OldThings.line(OLD.get(0)));
    }

    @Test
    void theAddressIsCheckedAndExplained() {
        for (String good : List.of("", "play.example.com", "a.gl.joinmc.link", "203.0.113.5:25565", "[2001:db8::1]:25565", "localhost")) {
            assertEquals(null, ServerAddress.problem(good), good);
        }
        for (String bad : List.of("two words", "a`b", "@everyone", "https://x.y", "x:port", "-a.com")) assertTrue(ServerAddress.problem(bad) != null, bad);
        String how = SetupContent.howToJoin(java.util.Map.of("chat", "5"), "play.example.com", "", "1.21.11");
        assertTrue(how.contains("\nplay.example.com\n") && how.contains("1.21.11") && how.contains("Add Server"));
        assertTrue(SetupContent.howToJoin(java.util.Map.of("chat", "5"), "", "phone.example.com:4321", "1.21.11").contains("port `4321`"));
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
                s.listed = OLD;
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
        Files.writeString(dir.resolve("b.json"), "{\"id\":\"dot\"," + head + "}");
        Files.writeString(dir.resolve("c.json"), "{\"id\":\"layout\",\"name\":\"L\",\"roles\":[{\"key\":\"a\",\"staff\":true}]}");
        Files.writeString(dir.resolve("d.json"), "{oops");
        List<String> warnings = new ArrayList<>();
        ThemeLoader.Library library = ThemeLoader.load(dir.toFile(), warnings::add);
        assertEquals(LIBRARY.looks().size() + 1, library.looks().size());
        assertEquals("N", library.look("dot").name());
        assertEquals(List.of("layout"), library.layouts().stream().map(Theme::id).collect(Collectors.toList()));
        assertEquals(1, warnings.size());
        assertTrue(warnings.get(0).contains("d.json"));
        SetupSession s = new SetupSession("abc", "1", SetupChoices.usual(Blueprint.Audience.FRIENDS, Blueprint.Size.SMALL).withLook("layout"));
        SetupPlanner.Plan plan = SetupPlanner.plan(library.theme(s.choices), Set.copyOf(Theme.FEATURES), (t, k, n) -> null);
        new SetupScreens(library).draw(s, new SetupRunner.Draft(plan, new SetupPreflight.Result(List.of(), List.of()), List.of(), false, List.of()));
    }

    @Test
    void oldOnesMayGoWhenEveryNewOneHasItsPlace() {
        SetupChoices choices = SetupChoices.usual(Blueprint.Audience.FRIENDS, Blueprint.Size.SMALL);
        SetupPlanner.Plan plan = SetupPlanner.plan(LIBRARY.theme(choices), Set.copyOf(Theme.FEATURES), (t, k, n) -> null);
        Map<String, String> ids = plan.items().stream().collect(Collectors.toMap(SetupPlanner.Item::key, SetupPlanner.Item::key));
        ServerBuilder.Result built = new ServerBuilder.Result(List.of(), List.of(), List.of(), List.of("a new name was refused"),
                List.of(), ids, Map.of(), Set.of());
        assertTrue(SetupRunner.complete(plan, built));
        ids.remove(plan.items().get(0).key());
        assertFalse(SetupRunner.complete(plan, built));
    }
}
