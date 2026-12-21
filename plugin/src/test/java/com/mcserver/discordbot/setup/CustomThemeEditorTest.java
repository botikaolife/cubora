package com.mcserver.discordbot.setup;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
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

    private static Theme big(int channels) {
        List<Theme.ChannelDef> defs = new ArrayList<>();
        for (int i = 0; i < channels; i++) defs.add(text("c" + i, "chan" + i));
        return new Theme("big", "Big", "d",
                List.of(new Theme.RoleDef("admin", "Admin", 1, true, true, List.of())),
                List.of(new Theme.CategoryDef("main", "MAIN", Theme.Access.PUBLIC, "", defs)), Map.of());
    }

    @Test
    void freshDraftIsThePlainBase() {
        CustomThemeEditor e = new CustomThemeEditor(base());
        assertTrue(e.isUnchanged());
        assertEquals(7, e.items().size());
        assertEquals("No changes yet: this is the plain Survival theme.", e.summary());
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
        assertTrue(e.summary().startsWith("1 left out (3 items gone in all)"));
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
        assertThrows(IllegalArgumentException.class, () -> e.clearRename("nope"));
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
    void clearRenameAndResetGoBackToTheBase() {
        CustomThemeEditor e = new CustomThemeEditor(base());
        e.rename("admin", "Owners");
        e.rename("member", "Players");
        e.clearRename("admin");
        assertFalse(e.item("admin").renamed());
        assertTrue(e.item("member").renamed());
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
    void toCustomThemeRoundTripsThroughTheStoredText() {
        CustomThemeEditor e = new CustomThemeEditor(base());
        e.toggleRemoved("lounge");
        e.rename("rules", "Read Me");
        CustomTheme saved = e.toCustomTheme();
        assertEquals(Set.of("lounge"), saved.removed());
        assertEquals(Map.of("rules", "Read Me"), saved.renames());
        CustomThemeEditor again = CustomThemeEditor.open(base(), saved.encode());
        assertNull(again.notice());
        assertTrue(again.item("lounge").removed());
        assertEquals("read-me", again.item("rules").name());
        assertEquals(saved, again.toCustomTheme());
    }

    @Test
    void openIgnoresNothingSavedAndALayoutForAnotherTheme() {
        assertTrue(CustomThemeEditor.open(base(), null).isUnchanged());
        assertTrue(CustomThemeEditor.open(base(), " ").isUnchanged());
        String other = new CustomTheme("pvp", Set.of("arena"), Map.of()).encode();
        CustomThemeEditor e = CustomThemeEditor.open(base(), other);
        assertTrue(e.isUnchanged());
        assertNull(e.notice());
    }

    @Test
    void openNamesADamagedOrOutOfDateLayoutAndStartsFresh() {
        CustomThemeEditor damaged = CustomThemeEditor.open(base(), "garbage");
        assertTrue(damaged.isUnchanged());
        assertNotNull(damaged.notice());
        assertTrue(damaged.notice().contains("damaged"));
        String stale = new CustomTheme("survival", Set.of("gone-channel"), Map.of("old", "New")).encode();
        CustomThemeEditor e = CustomThemeEditor.open(base(), stale);
        assertTrue(e.isUnchanged());
        assertTrue(e.notice().contains("gone-channel, old"));
    }

    @Test
    void cannotBeBasedOnACustomTheme() {
        Theme custom = new CustomThemeEditor(base()).preview().theme();
        assertThrows(IllegalArgumentException.class, () -> new CustomThemeEditor(custom));
    }

    @Test
    void pagesHoldAtMostTwentyFiveAndCoverEveryItem() {
        CustomThemeEditor small = new CustomThemeEditor(base());
        assertEquals(1, small.pageCount());
        assertEquals(7, small.page(0).size());
        CustomThemeEditor e = new CustomThemeEditor(big(60)); // 62 items
        assertEquals(3, e.pageCount());
        assertEquals(25, e.page(0).size());
        assertEquals(25, e.page(1).size());
        assertEquals(12, e.page(2).size());
        List<String> seen = new ArrayList<>();
        for (int i = 0; i < e.pageCount(); i++) e.page(i).forEach(item -> seen.add(item.key()));
        assertEquals(62, seen.size());
        assertEquals(62, Set.copyOf(seen).size());
        assertEquals(e.page(2), e.page(99));
        assertEquals(e.page(0), e.page(-5));
        assertEquals(1, new CustomThemeEditor(big(23)).pageCount()); // exactly 25 items: one page
        assertEquals(2, new CustomThemeEditor(big(24)).pageCount()); // 26 items: two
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
}
