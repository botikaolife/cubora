package com.mcserver.discordbot.setup;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Session 10A: the preview and the build must agree, and a theme must not ask for something the builder cannot do. */
class PlannerReviewTest {

    private static final SetupPlanner.Existing NOTHING = new SetupPlanner.Existing() {
        @Override public boolean role(String name) { return false; }
        @Override public boolean category(String name) { return false; }
        @Override public boolean channel(Theme.Kind kind, String name, String categoryName) { return false; }
    };

    private static Theme.ChannelDef text(String key, String name) {
        return new Theme.ChannelDef(key, name, Theme.Kind.TEXT, "", Theme.Access.PUBLIC, "");
    }

    private static Theme.ChannelDef voice(String key, String name) {
        return new Theme.ChannelDef(key, name, Theme.Kind.VOICE, "", Theme.Access.PUBLIC, "voice");
    }

    private static Theme.RoleDef role(String key, String name) {
        return new Theme.RoleDef(key, name, 1, false, true, List.of());
    }

    private static Theme.CategoryDef category(String key, String name, String feature, Theme.ChannelDef... channels) {
        return new Theme.CategoryDef(key, name, Theme.Access.PUBLIC, feature, List.of(channels));
    }

    private static Theme theme(List<Theme.RoleDef> roles, Theme.CategoryDef... categories) {
        return new Theme("t", "T", "d", roles, List.of(categories), Map.of());
    }

    // --- ThemeRules ----------------------------------------------------------------------------------

    @Test
    void distinctNamesPass() {
        ThemeRules.requireDistinctNames(List.of(role("a", "Admin"), role("m", "Member")),
                List.of(category("c1", "INFO", "", text("t1", "chat")), category("c2", "VOICE", "voice", voice("v1", "chat"))));
    }

    @Test
    void twoRolesWithOneNameAreRefusedIgnoringCase() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> ThemeRules.requireDistinctNames(List.of(role("a", "Admin"), role("b", "admin")), List.of()));
        assertEquals("two roles are called admin", e.getMessage());
    }

    @Test
    void twoCategoriesWithOneNameAreRefused() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> ThemeRules.requireDistinctNames(List.of(), List.of(category("a", "INFO", "", text("x", "x")), category("b", "info", "", text("y", "y")))));
        assertEquals("two categories are called info", e.getMessage());
    }

    @Test
    void sameTextChannelNameInTwoCategoriesIsRefusedAndNamesBoth() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> ThemeRules.requireDistinctNames(List.of(), List.of(category("a", "ONE", "", text("x", "general")), category("b", "TWO", "", text("y", "General")))));
        assertEquals("two text channels are called General (in ONE and TWO)", e.getMessage());
    }

    @Test
    void aTextAndAVoiceChannelMayShareAName() {
        ThemeRules.requireDistinctNames(List.of(), List.of(category("a", "ONE", "", text("x", "lounge"), voice("y", "lounge"))));
    }

    @Test
    void aChannelMayBeAsStrictAsItsCategoryOrStricterNeverMoreOpen() {
        for (Theme.Access cat : Theme.Access.values()) {
            for (Theme.Access ch : Theme.Access.values()) {
                if (ch.ordinal() >= cat.ordinal()) {
                    ThemeRules.requireChannelAccess("c", ch, "cat", cat);
                } else {
                    IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> ThemeRules.requireChannelAccess("c", ch, "cat", cat));
                    assertTrue(e.getMessage().startsWith("channel c is more open than its category cat"));
                }
            }
        }
    }

    // --- planner mirrors the builder -----------------------------------------------------------------

    @Test
    void aRepeatedChannelNameIsPlannedAsReusedBecauseTheBuilderFindsTheFirst() {
        Theme t = theme(List.of(role("a", "Admin")),
                category("c1", "ONE", "", text("t1", "general")), category("c2", "TWO", "", text("t2", "general")));
        SetupPlanner.Plan plan = SetupPlanner.plan(t, Set.of(), NOTHING);
        assertEquals(5, plan.items().size());
        assertEquals(4L, plan.toCreate()); // role, two categories, one channel
        assertEquals(1L, plan.reused());
        assertFalse(plan.items().stream().filter(i -> i.key().equals("t1")).findFirst().orElseThrow().exists());
        assertTrue(plan.items().stream().filter(i -> i.key().equals("t2")).findFirst().orElseThrow().exists());
    }

    @Test
    void aRepeatedRoleOrCategoryNameIsPlannedAsReused() {
        Theme t = theme(List.of(role("a", "Admin"), role("b", "ADMIN")),
                category("c1", "INFO", "", text("t1", "one")), category("c2", "info", "", text("t2", "two")));
        SetupPlanner.Plan plan = SetupPlanner.plan(t, Set.of(), NOTHING);
        assertEquals(2L, plan.reused());
        assertEquals(4L, plan.toCreate());
    }

    @Test
    void aRoleAndACategoryMayShareAName() {
        Theme t = theme(List.of(role("a", "Info")), category("c1", "Info", "", text("t1", "x")));
        assertEquals(0L, SetupPlanner.plan(t, Set.of(), NOTHING).reused());
    }

    @Test
    void textAndVoiceOfOneNameAreBothCreated() {
        Theme t = theme(List.of(), category("c1", "ONE", "", text("t1", "lounge"), voice("v1", "lounge")));
        assertEquals(0L, SetupPlanner.plan(t, Set.of("voice"), NOTHING).reused());
    }

    @Test
    void aChannelOfASwitchedOffFeatureDoesNotClaimTheName() {
        Theme t = theme(List.of(),
                category("c1", "VOICE", "voice", voice("v1", "lounge")), category("c2", "TWO", "", new Theme.ChannelDef("v2", "lounge", Theme.Kind.VOICE, "", Theme.Access.PUBLIC, "")));
        SetupPlanner.Plan plan = SetupPlanner.plan(t, Set.of(), NOTHING); // "voice" is off: category c1 is skipped
        assertFalse(plan.has("v1"));
        assertTrue(plan.has("v2"));
        assertEquals(0L, plan.reused());
    }

    @Test
    void anExistingServerThingStillCountsAsReused() {
        SetupPlanner.Existing hasLounge = new SetupPlanner.Existing() {
            @Override public boolean role(String name) { return false; }
            @Override public boolean category(String name) { return false; }
            @Override public boolean channel(Theme.Kind kind, String name, String categoryName) { return name.equals("a"); }
        };
        Theme t = theme(List.of(), category("c1", "ONE", "", text("t1", "a"), text("t2", "b")));
        assertEquals(1L, SetupPlanner.plan(t, Set.of(), hasLounge).reused());
    }

    // --- custom layouts cannot merge two channels ----------------------------------------------------

    @Test
    void renamingAChannelToANameUsedInAnotherCategoryIsRefused() {
        Theme base = new Theme("base", "Base", "d", List.of(role("a", "Admin")),
                List.of(category("c1", "ONE", "", text("t1", "general")), category("c2", "TWO", "", text("t2", "chat"))), Map.of());
        CustomTheme custom = new CustomTheme("base", Set.of(), Map.of("t2", "General"));
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> custom.apply(base));
        assertEquals("two channels are called general (in ONE and TWO)", e.getMessage());
        // leaving the first one out makes the rename fine
        assertEquals("general", new CustomTheme("base", Set.of("t1"), Map.of("t2", "General")).apply(base).categories().get(0).channels().get(0).name());
    }
}
