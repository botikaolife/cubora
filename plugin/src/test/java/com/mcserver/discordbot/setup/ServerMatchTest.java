package com.mcserver.discordbot.setup;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mcserver.discordbot.setup.SetupPlanner.Type;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** What {@code /setup} finds on a server: an empty new one, one people already use, and one it built itself. */
class ServerMatchTest {

    private static ServerMatch.Thing thing(String id, Type type, String name) {
        return new ServerMatch.Thing(id, type, name, null);
    }

    private static ServerMatch match(List<ServerMatch.Thing> things, MadeItems made, String chat, boolean restyle) {
        return new ServerMatch(new ServerMatch.Snapshot(things, 0, 5), made, chat, restyle);
    }

    private static final List<ServerMatch.Thing> NEW_SERVER = List.of(
            thing("1", Type.CATEGORY, "Szöveges csatornák"), thing("2", Type.CATEGORY, "Hangcsatornák"),
            new ServerMatch.Thing("3", Type.TEXT, "általános", "1"), new ServerMatch.Thing("4", Type.VOICE, "Általános", "2"));

    private static SetupPlanner.Plan plan(SetupPlanner.Existing existing, String look) {
        SetupChoices choices = SetupChoices.usual(Blueprint.Audience.FRIENDS, Blueprint.Size.SMALL).withLook(look);
        Look found = ThemeLoader.bundled().stream().filter(l -> l.id().equals(look)).findFirst().orElseThrow();
        return SetupPlanner.plan(Blueprint.compose(choices, found), Set.copyOf(Theme.FEATURES), existing);
    }

    @Test
    void theDefaultChannelsOfAnEmptyServerAreTakenOverInAnyLanguage() {
        ServerMatch.Snapshot fresh = new ServerMatch.Snapshot(NEW_SERVER, 0, 1);
        assertTrue(fresh.untouched());
        SetupPlanner.Plan plan = plan(new ServerMatch(fresh, MadeItems.NONE, null, false), "classic");
        assertEquals("3", plan.item("chat").match().id());
        assertEquals("1", plan.item("talk").match().id());
        assertEquals("4", plan.item("lounge").match().id());
        assertEquals("2", plan.item("voice-rooms").match().id());
        assertEquals(4, plan.restyled());
        assertEquals(0, plan.reused());
    }

    @Test
    void aServerWithPeopleRolesOrMoreChannelsIsNotTakenOver() {
        assertFalse(new ServerMatch.Snapshot(NEW_SERVER, 0, 2).untouched());
        assertFalse(new ServerMatch.Snapshot(NEW_SERVER, 1, 1).untouched());
        List<ServerMatch.Thing> more = new java.util.ArrayList<>(NEW_SERVER);
        more.add(thing("5", Type.ROLE, "Friends"));
        assertFalse(new ServerMatch.Snapshot(more, 0, 1).untouched());
        assertEquals(0, plan(new ServerMatch(new ServerMatch.Snapshot(NEW_SERVER, 0, 2), MadeItems.NONE, null, false), "classic").restyled());
    }

    @Test
    void theChatIsFoundWhateverItIsCalledAndNotRenamed() {
        for (String name : List.of("general", "chat", "💬」general", "main-chat", "💬┃chat", "általános")) {
            SetupPlanner.Match found = match(List.of(thing("1", Type.TEXT, "news"), thing("2", Type.TEXT, name)), MadeItems.NONE, null, false)
                    .find(Type.TEXT, "chat", "☕・living-room");
            assertEquals("2", found.id(), name);
            assertFalse(found.restyle());
        }
        assertNull(match(List.of(thing("1", Type.TEXT, "news")), MadeItems.NONE, null, false).find(Type.TEXT, "chat", "general"));
    }

    @Test
    void thePickedChatWins() {
        List<ServerMatch.Thing> things = List.of(thing("1", Type.TEXT, "general"), thing("2", Type.TEXT, "smp-talk"));
        assertEquals("2", match(things, MadeItems.NONE, "2", false).find(Type.TEXT, "chat", "general").id());
        assertEquals("1", match(things, MadeItems.NONE, "gone", false).find(Type.TEXT, "chat", "general").id());
    }

    @Test
    void decorationDoesNotHideAChannelAndOneChannelIsNotUsedTwice() {
        ServerMatch m = match(List.of(thing("1", Type.TEXT, "📜┃rules")), MadeItems.NONE, null, false);
        assertEquals("1", m.find(Type.TEXT, "rules", "⚖️┃laws").id());
        assertNull(m.find(Type.TEXT, "other", "rules"));
    }

    @Test
    void anotherThemeRenamesOurOwnChannelsAndLeavesTheOnesAnAdminRenamed() {
        MadeItems made = new MadeItems(Map.of("chat", new MadeItems.Made("1", "💬」general"), "media", new MadeItems.Made("2", "📸」screenshots")));
        ServerMatch m = match(List.of(thing("1", Type.TEXT, "💬」general"), thing("2", Type.TEXT, "our-pics")), made, null, false);
        assertTrue(m.find(Type.TEXT, "chat", "☕・living-room").restyle());
        SetupPlanner.Match media = m.find(Type.TEXT, "media", "🖼️・photo-wall");
        assertEquals("2", media.id());
        assertFalse(media.restyle());
        assertFalse(match(List.of(thing("1", Type.TEXT, "💬」general")), made, null, false).find(Type.TEXT, "chat", "💬」general").restyle());
        assertNull(match(List.of(), made, null, false).find(Type.TEXT, "chat", "general"), "a deleted channel is made again");
    }

    @Test
    void oldChannelsAreRenamedOnlyWhenAsked() {
        List<ServerMatch.Thing> things = List.of(thing("1", Type.TEXT, "general"));
        assertFalse(match(things, MadeItems.NONE, null, false).find(Type.TEXT, "chat", "💬」general").restyle());
        assertTrue(match(things, MadeItems.NONE, null, true).find(Type.TEXT, "chat", "💬」general").restyle());
    }

    @Test
    void whatWasMadeSurvivesBeingStored() {
        MadeItems made = new MadeItems(Map.of("chat", new MadeItems.Made("1", "a|b=c")));
        assertEquals(made, MadeItems.decode(made.encode()));
        assertEquals(MadeItems.NONE, MadeItems.decode(null));
        assertEquals("2", made.with(Map.of("chat", new MadeItems.Made("2", "x"))).items().get("chat").id());
    }

    @Test
    void thePreviewMarksOnlyAServerThatHasSomethingAndIsCutAtALine() {
        SetupPlanner.Existing nothing = (type, key, name) -> null;
        String fresh = SetupPlanner.preview(plan(nothing, "classic"), 3500);
        assertTrue(fresh.contains("⨠「💬」general"));
        assertFalse(fresh.contains("➕"));
        String some = SetupPlanner.preview(plan(match(List.of(thing("1", Type.TEXT, "general")), MadeItems.NONE, null, true), "classic"), 3500);
        assertTrue(some.contains("✏️ # ⨠「💬」general  (now general)"), some);
        assertTrue(some.contains("➕"));
        String cut = SetupPlanner.preview(plan(nothing, "classic"), 200);
        assertTrue(cut.length() <= 200);
        assertTrue(cut.matches("(?s).*…and \\d+ more lines"), cut);
    }
}
