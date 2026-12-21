package com.mcserver.discordbot.setup;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import org.junit.jupiter.api.Test;

/** Session 10B1: a build that would fail part-way is refused up front, and surprises are warned about. */
class SetupPreflightTest {

    private static final Set<String> NO_PERMISSIONS = Set.of();

    private static Theme.RoleDef role(String key, String name, boolean staff, String... permissions) {
        return new Theme.RoleDef(key, name, 1, false, staff, List.of(permissions));
    }

    private static Theme.ChannelDef channel(String key, String name, Theme.Kind kind, Theme.Access access) {
        return new Theme.ChannelDef(key, name, kind, "", access, "");
    }

    private static Theme.CategoryDef category(String key, String name, Theme.Access access, Theme.ChannelDef... channels) {
        return new Theme.CategoryDef(key, name, access, "", List.of(channels));
    }

    private static Theme theme(List<Theme.RoleDef> roles, Theme.CategoryDef... categories) {
        return new Theme("t", "T", "d", roles, List.of(categories), Map.of());
    }

    private static SetupPlanner.Existing existing(Predicate<String> has) {
        return new SetupPlanner.Existing() {
            @Override public boolean role(String name) { return has.test("role " + name); }
            @Override public boolean category(String name) { return has.test("category " + name); }
            @Override public boolean channel(Theme.Kind kind, String name, String categoryName) { return has.test("channel " + name); }
        };
    }

    private static SetupPlanner.Plan plan(Theme theme, Predicate<String> has) {
        return SetupPlanner.plan(theme, Set.of(), existing(has));
    }

    private static SetupPreflight.Facts facts(int roles, int channels, Set<String> permissions) {
        return new SetupPreflight.Facts(roles, channels, name -> 0, permissions);
    }

    private static Theme.CategoryDef categoryWithChannels(String name, int count) {
        List<Theme.ChannelDef> channels = new ArrayList<>();
        for (int i = 0; i < count; i++) channels.add(channel("c" + i, "chan-" + i, Theme.Kind.TEXT, Theme.Access.PUBLIC));
        return new Theme.CategoryDef("cat", name, Theme.Access.PUBLIC, "", channels);
    }

    @Test
    void aPlainPlanPasses() {
        Theme t = theme(List.of(role("r", "Member", false)), category("cat", "Info", Theme.Access.PUBLIC,
                channel("a", "rules", Theme.Kind.TEXT, Theme.Access.READ_ONLY)));
        SetupPreflight.Result result = SetupPreflight.check(plan(t, n -> false), facts(10, 10, NO_PERMISSIONS));
        assertTrue(result.ok());
        assertTrue(result.warnings().isEmpty());
    }

    @Test
    void roleLimitIsExactlyTwoHundredFifty() {
        Theme t = theme(List.of(role("a", "A", false), role("b", "B", false), role("c", "C", false)));
        assertTrue(SetupPreflight.check(plan(t, n -> false), facts(247, 0, NO_PERMISSIONS)).ok());
        SetupPreflight.Result over = SetupPreflight.check(plan(t, n -> false), facts(248, 0, NO_PERMISSIONS));
        assertFalse(over.ok());
        assertTrue(over.blockers().get(0).contains("248"));
        assertTrue(over.blockers().get(0).contains("adds 3"));
    }

    @Test
    void existingRolesDoNotCountTowardsTheLimit() {
        Theme t = theme(List.of(role("a", "A", false), role("b", "B", false), role("c", "C", false)));
        assertTrue(SetupPreflight.check(plan(t, n -> n.equals("role A") || n.equals("role B")), facts(249, 0, NO_PERMISSIONS)).ok());
    }

    @Test
    void channelLimitCountsCategoriesToo() {
        Theme t = theme(List.of(), category("cat", "Info", Theme.Access.PUBLIC,
                channel("a", "one", Theme.Kind.TEXT, Theme.Access.PUBLIC), channel("b", "two", Theme.Kind.TEXT, Theme.Access.PUBLIC)));
        assertTrue(SetupPreflight.check(plan(t, n -> false), facts(0, 497, NO_PERMISSIONS)).ok());
        SetupPreflight.Result over = SetupPreflight.check(plan(t, n -> false), facts(0, 498, NO_PERMISSIONS));
        assertFalse(over.ok());
        assertTrue(over.blockers().get(0).contains("adds 3"));
    }

    @Test
    void reusedChannelsAndCategoriesAddNothing() {
        Theme t = theme(List.of(), category("cat", "Info", Theme.Access.PUBLIC,
                channel("a", "one", Theme.Kind.TEXT, Theme.Access.PUBLIC), channel("b", "two", Theme.Kind.TEXT, Theme.Access.PUBLIC)));
        assertTrue(SetupPreflight.check(plan(t, n -> n.equals("category Info") || n.equals("channel one")), facts(0, 499, NO_PERMISSIONS)).ok());
    }

    @Test
    void aNewCategoryMayHoldFiftyChannelsAndNotFiftyOne() {
        assertTrue(SetupPreflight.check(plan(theme(List.of(), categoryWithChannels("Big", 50)), n -> false), facts(0, 0, NO_PERMISSIONS)).ok());
        SetupPreflight.Result over = SetupPreflight.check(plan(theme(List.of(), categoryWithChannels("Big", 51)), n -> false), facts(0, 0, NO_PERMISSIONS));
        assertFalse(over.ok());
        assertTrue(over.blockers().get(0).contains("\"Big\""));
        assertTrue(over.blockers().get(0).contains("51"));
    }

    @Test
    void anExistingCategoryCountsWhatItAlreadyHolds() {
        Theme t = theme(List.of(), categoryWithChannels("Big", 2));
        SetupPreflight.Facts full = new SetupPreflight.Facts(0, 0, name -> name.equals("Big") ? 49 : 0, NO_PERMISSIONS);
        assertFalse(SetupPreflight.check(plan(t, n -> n.equals("category Big")), full).ok());
        SetupPreflight.Facts room = new SetupPreflight.Facts(0, 0, name -> 48, NO_PERMISSIONS);
        assertTrue(SetupPreflight.check(plan(t, n -> n.equals("category Big")), room).ok());
    }

    @Test
    void theCategoryCountIsNotAskedForANewCategory() {
        Theme t = theme(List.of(), categoryWithChannels("Fresh", 2));
        List<String> asked = new ArrayList<>();
        SetupPreflight.Facts f = new SetupPreflight.Facts(0, 0, name -> { asked.add(name); return 99; }, NO_PERMISSIONS);
        assertTrue(SetupPreflight.check(plan(t, n -> false), f).ok());
        assertTrue(asked.isEmpty());
    }

    @Test
    void staffVoiceNeedsConnect() {
        Theme t = theme(List.of(role("s", "Staff", true)), category("cat", "Staff", Theme.Access.STAFF,
                channel("v", "Staff Room", Theme.Kind.VOICE, Theme.Access.STAFF)));
        SetupPreflight.Result missing = SetupPreflight.check(plan(t, n -> false), facts(0, 0, NO_PERMISSIONS));
        assertFalse(missing.ok());
        assertTrue(missing.blockers().get(0).contains("Connect"));
        assertTrue(SetupPreflight.check(plan(t, n -> false), facts(0, 0, Set.of("VOICE_CONNECT"))).ok());
        assertTrue(SetupPreflight.check(plan(t, n -> false), facts(0, 0, Set.of("ADMINISTRATOR"))).ok());
    }

    @Test
    void connectIsNotNeededForPublicVoiceOrAVoiceChannelThatExists() {
        Theme open = theme(List.of(), category("cat", "Fun", Theme.Access.PUBLIC, channel("v", "Lounge", Theme.Kind.VOICE, Theme.Access.PUBLIC)));
        assertTrue(SetupPreflight.check(plan(open, n -> false), facts(0, 0, NO_PERMISSIONS)).ok());
        Theme staff = theme(List.of(), category("cat", "Staff", Theme.Access.STAFF, channel("v", "Staff Room", Theme.Kind.VOICE, Theme.Access.STAFF)));
        assertTrue(SetupPreflight.check(plan(staff, n -> n.equals("channel Staff Room")), facts(0, 0, NO_PERMISSIONS)).ok());
    }

    @Test
    void connectIsNotNeededForAReadOnlyVoiceChannel() {
        Theme t = theme(List.of(role("s", "Staff", true)), category("cat", "Info", Theme.Access.PUBLIC,
                channel("v", "Stage", Theme.Kind.VOICE, Theme.Access.READ_ONLY)));
        assertTrue(SetupPreflight.check(plan(t, n -> false), facts(0, 0, NO_PERMISSIONS)).ok());
    }

    @Test
    void aNewRoleThatCannotGetItsPermissionsIsWarnedAbout() {
        Theme t = theme(List.of(role("m", "Mod", true, "KICK_MEMBERS", "MESSAGE_MANAGE")));
        SetupPreflight.Result result = SetupPreflight.check(plan(t, n -> false), facts(0, 0, Set.of("MESSAGE_MANAGE")));
        assertTrue(result.ok());
        assertEquals(1, result.warnings().size());
        assertTrue(result.warnings().get(0).contains("Kick Members"));
        assertFalse(result.warnings().get(0).contains("Message Manage"));
    }

    @Test
    void noPermissionWarningWhenTheBotHasThemOrIsAdministratorOrTheRoleExists() {
        Theme t = theme(List.of(role("m", "Mod", true, "KICK_MEMBERS")));
        assertTrue(SetupPreflight.check(plan(t, n -> false), facts(0, 0, Set.of("KICK_MEMBERS"))).warnings().isEmpty());
        assertTrue(SetupPreflight.check(plan(t, n -> false), facts(0, 0, Set.of("ADMINISTRATOR"))).warnings().isEmpty());
        assertTrue(SetupPreflight.check(plan(t, n -> n.equals("role Mod")), facts(0, 0, NO_PERMISSIONS)).warnings().isEmpty());
    }

    @Test
    void anExistingStaffRoleIsWarnedAboutWhenStaffChannelsAreMade() {
        Theme t = theme(List.of(role("m", "Moderator", true)), category("cat", "Staff", Theme.Access.STAFF,
                channel("a", "staff-chat", Theme.Kind.TEXT, Theme.Access.STAFF)));
        SetupPreflight.Result result = SetupPreflight.check(plan(t, n -> n.equals("role Moderator")), facts(0, 0, NO_PERMISSIONS));
        assertTrue(result.ok());
        assertEquals(1, result.warnings().size());
        assertTrue(result.warnings().get(0).contains("\"Moderator\""));
    }

    @Test
    void noStaffWarningWhenNothingRestrictedIsMadeOrTheRoleIsNotStaffOrIsNew() {
        Theme publicOnly = theme(List.of(role("m", "Moderator", true)), category("cat", "Info", Theme.Access.PUBLIC,
                channel("a", "general", Theme.Kind.TEXT, Theme.Access.PUBLIC)));
        assertTrue(SetupPreflight.check(plan(publicOnly, n -> n.equals("role Moderator")), facts(0, 0, NO_PERMISSIONS)).warnings().isEmpty());

        Theme notStaff = theme(List.of(role("m", "Member", false)), category("cat", "Staff", Theme.Access.STAFF,
                channel("a", "staff-chat", Theme.Kind.TEXT, Theme.Access.STAFF)));
        assertTrue(SetupPreflight.check(plan(notStaff, n -> n.equals("role Member")), facts(0, 0, NO_PERMISSIONS)).warnings().isEmpty());

        Theme fresh = theme(List.of(role("m", "Moderator", true)), category("cat", "Staff", Theme.Access.STAFF,
                channel("a", "staff-chat", Theme.Kind.TEXT, Theme.Access.STAFF)));
        assertTrue(SetupPreflight.check(plan(fresh, n -> false), facts(0, 0, NO_PERMISSIONS)).warnings().isEmpty());
    }

    @Test
    void aReadOnlyChannelAlsoCountsAsRestricted() {
        Theme t = theme(List.of(role("m", "Moderator", true)), category("cat", "Info", Theme.Access.PUBLIC,
                channel("a", "rules", Theme.Kind.TEXT, Theme.Access.READ_ONLY)));
        assertEquals(1, SetupPreflight.check(plan(t, n -> n.equals("role Moderator")), facts(0, 0, NO_PERMISSIONS)).warnings().size());
    }

    @Test
    void permissionNamesAreReadable() {
        assertEquals("Kick Members", SetupPreflight.pretty("KICK_MEMBERS"));
        assertEquals("Moderate Members", SetupPreflight.pretty("MODERATE_MEMBERS"));
        assertEquals("Administrator", SetupPreflight.pretty("ADMINISTRATOR"));
    }
}
