package com.mcserver.discordbot.setup;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class CustomThemeEditorTest {

    private static Theme.ChannelDef text(String key, String name) {
        return new Theme.ChannelDef(key, name, Theme.Kind.TEXT, "", Theme.Access.PUBLIC, "");
    }

    private static Theme.ChannelDef voice(String key, String name) {
        return new Theme.ChannelDef(key, name, Theme.Kind.VOICE, "", Theme.Access.PUBLIC, "voice");
    }

    /** 2 roles (one staff), 2 categories, 3 channels: 7 items. */
    private static Theme base() {
        return new Theme("survival", "Survival", "d",
                List.of(new Theme.RoleDef("admin", "Admin", 1, true, true, List.of()),
                        new Theme.RoleDef("member", "Member", 2, false, false, List.of())),
                List.of(new Theme.CategoryDef("info", "INFO", Theme.Access.PUBLIC, "",
                                List.of(text("welcome", "welcome"), text("rules", "rules"))),
                        new Theme.CategoryDef("voice-cat", "VOICE", Theme.Access.PUBLIC, "voice",
                                List.of(voice("lounge", "Lounge")))),
                Map.of("welcome-channel", "welcome", "rules-channel", "rules"));
    }

    @Test
    void freshDraftIsThePlainBase() {
        CustomThemeEditor e = new CustomThemeEditor(base());
        assertTrue(e.isUnchanged());
        assertEquals(7, e.items().size());
        assertEquals("No changes yet", e.summary());
        assertEquals(base().categories(), e.preview().theme().categories());
    }

    @Test
    void itemsComeInDisplayOrderWithKinds() {
        List<String> keys = new CustomThemeEditor(base()).items().stream().map(CustomThemeEditor.Item::key).toList();
        assertEquals(List.of("admin", "member", "info", "welcome", "rules", "voice-cat", "lounge"), keys);
        assertEquals(CustomThemeEditor.Kind.CATEGORY, new CustomThemeEditor(base()).item("info").kind());
        assertEquals("info", new CustomThemeEditor(base()).item("rules").parentKey());
    }

    @Test
    void toggleLeavesOutAndPutsBack() {
        CustomThemeEditor e = new CustomThemeEditor(base());
        assertTrue(e.toggleRemoved("rules"));
        assertTrue(e.item("rules").removed());
        assertFalse(e.isUnchanged());
        assertFalse(e.toggleRemoved("rules"));
        assertTrue(e.isUnchanged());
    }

    @Test
    void leavingOutACategoryMarksItsChannelsAsGoneWithIt() {
        CustomThemeEditor e = new CustomThemeEditor(base());
        e.toggleRemoved("info");
        assertTrue(e.item("welcome").removedByParent());
        assertFalse(e.item("welcome").removed());
        assertTrue(e.item("welcome").gone());
        assertFalse(e.item("lounge").gone());
        assertEquals("3 left out, 0 renamed", e.summary());
        assertTrue(CustomThemeEditor.label(e.item("welcome")).endsWith("(left out with its category)"));
        // a channel ticked itself as well as its category counts as removed, not removed-by-parent
        e.toggleRemoved("rules");
        assertTrue(e.item("rules").removed());
        assertFalse(e.item("rules").removedByParent());
    }

    @Test
    void previewLeavesOutWhatWasTickedAndKeepsTheRest() {
        CustomThemeEditor e = new CustomThemeEditor(base());
        e.toggleRemoved("voice-cat");
        e.toggleRemoved("member");
        Theme t = e.preview().theme();
        assertEquals("custom", t.id());
        assertEquals(1, t.roles().size());
        assertEquals(1, t.categories().size());
        assertFalse(t.bindings().isEmpty());
    }

    @Test
    void unknownKeysAreRefusedEverywhere() {
        CustomThemeEditor e = new CustomThemeEditor(base());
        assertThrows(IllegalArgumentException.class, () -> e.toggleRemoved("nope"));
        assertThrows(IllegalArgumentException.class, () -> e.rename("nope", "x"));
        assertThrows(IllegalArgumentException.class, () -> e.item("nope"));
        assertTrue(e.isUnchanged());
    }

    @Test
    void renameChangesTheNameShownAndBuilt() {
        CustomThemeEditor e = new CustomThemeEditor(base());
        e.rename("admin", "  Owners ");
        assertEquals("Owners", e.item("admin").name());
        assertTrue(e.item("admin").renamed());
        assertEquals("🎭 Owners (was Admin)", CustomThemeEditor.label(e.item("admin")));
        assertEquals("Owners", e.preview().theme().roles().get(0).name());
    }

    @Test
    void renamedTextChannelShowsTheNameDiscordWillGet() {
        CustomThemeEditor e = new CustomThemeEditor(base());
        e.rename("welcome", "Start Here");
        assertEquals("start-here", e.item("welcome").name());
        assertEquals("start-here", e.preview().theme().categories().get(0).channels().get(0).name());
    }

    @Test
    void renamingBackToTheBaseNameClearsTheRename() {
        CustomThemeEditor e = new CustomThemeEditor(base());
        e.rename("admin", "Owners");
        e.rename("admin", "Admin");
        assertTrue(e.isUnchanged());
        e.rename("welcome", "Welcome"); // same channel name once lower-cased
        assertTrue(e.isUnchanged());
    }

    @Test
    void badNameChangesNothing() {
        CustomThemeEditor e = new CustomThemeEditor(base());
        e.rename("admin", "Owners");
        assertThrows(IllegalArgumentException.class, () -> e.rename("admin", "   "));
        assertThrows(IllegalArgumentException.class, () -> e.rename("admin", "a\nb"));
        assertThrows(IllegalArgumentException.class, () -> e.rename("admin", "x".repeat(101)));
        assertThrows(IllegalArgumentException.class, () -> e.rename("admin", null));
        assertEquals("Owners", e.item("admin").name());
    }

    @Test
    void resetGoesBackToTheBase() {
        CustomThemeEditor e = new CustomThemeEditor(base());
        e.rename("admin", "Owners");
        e.rename("member", "Players");
        e.toggleRemoved("rules");
        e.reset();
        assertTrue(e.isUnchanged());
    }

    @Test
    void aDraftThatWouldNotBuildIsReportedAndNeverSaved() {
        CustomThemeEditor e = new CustomThemeEditor(base());
        e.toggleRemoved("admin"); // the only staff role
        CustomThemeEditor.Preview p = e.preview();
        assertNull(p.theme());
        assertEquals("keep at least one staff role", p.problem());
        assertThrows(IllegalArgumentException.class, e::toCustomTheme);
        e.toggleRemoved("admin");
        e.rename("member", "Everyone");
        e.rename("admin", "everyone");
        assertEquals("a role cannot be called everyone", e.preview().problem());
    }

    @Test
    void earlierEditsAreCarriedOn() {
        CustomThemeEditor e = new CustomThemeEditor(base());
        e.toggleRemoved("lounge");
        e.rename("rules", "Read Me");
        CustomTheme saved = e.toCustomTheme();
        assertEquals(Set.of("lounge"), saved.removed());
        assertEquals(Map.of("rules", "Read Me"), saved.renames());
        CustomThemeEditor again = new CustomThemeEditor(base(), saved);
        assertTrue(again.item("lounge").removed());
        assertEquals("read-me", again.item("rules").name());
        assertEquals(saved, again.toCustomTheme());
    }

    @Test
    void cannotBeBasedOnACustomTheme() {
        Theme custom = new CustomThemeEditor(base()).preview().theme();
        assertThrows(IllegalArgumentException.class, () -> new CustomThemeEditor(custom));
    }

    @Test
    void labelFitsASelectOptionAndShowsWhatChanged() {
        CustomThemeEditor e = new CustomThemeEditor(base());
        assertEquals("# welcome", CustomThemeEditor.label(e.item("welcome")));
        assertEquals("📁 INFO", CustomThemeEditor.label(e.item("info")));
        e.toggleRemoved("member");
        assertEquals("🎭 Member (left out)", CustomThemeEditor.label(e.item("member")));
        e.rename("admin", "x".repeat(100));
        assertEquals(100, CustomThemeEditor.label(e.item("admin")).length());
        assertTrue(CustomThemeEditor.label(e.item("admin")).endsWith("…"));
    }

    @Test
    void sectionsAreTheRolesAndThenEachCategoryWithItsChannels() {
        CustomThemeEditor e = new CustomThemeEditor(base());
        assertEquals(List.of("Roles", "INFO", "VOICE"), e.sections().stream().map(CustomThemeEditor.Item::name).toList());
        assertEquals(List.of("admin", "member"), e.itemsIn(CustomThemeEditor.ROLES).stream().map(CustomThemeEditor.Item::key).toList());
        assertEquals(List.of("info", "welcome", "rules"), e.itemsIn("info").stream().map(CustomThemeEditor.Item::key).toList());
    }
}
