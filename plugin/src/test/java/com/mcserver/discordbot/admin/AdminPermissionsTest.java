package com.mcserver.discordbot.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class AdminPermissionsTest {

    private final AdminPermissions perms = new AdminPermissions(Set.of("helper-role"), Set.of("admin-role"), Set.of("owner-user"));

    @Test
    void defaultIsDeny() {
        AdminPermissions empty = new AdminPermissions(Set.of(), Set.of(), Set.of());
        assertEquals(Tier.NONE, empty.resolve("u", List.of("any-role"), false));
    }

    @Test
    void rolesMapToTiersAndHighestWins() {
        assertEquals(Tier.HELPER, perms.resolve("u", List.of("helper-role"), false));
        assertEquals(Tier.ADMIN, perms.resolve("u", List.of("admin-role"), false));
        assertEquals(Tier.ADMIN, perms.resolve("u", List.of("helper-role", "admin-role"), false));
        assertEquals(Tier.NONE, perms.resolve("u", List.of("random-role"), false));
    }

    @Test
    void discordAdministratorIsAdminButNeverOwner() {
        assertEquals(Tier.ADMIN, perms.resolve("u", List.of(), true));
        assertEquals(Tier.ADMIN, perms.resolve("u", List.of("helper-role"), true));
    }

    @Test
    void ownerIsOnlyByUserId() {
        assertEquals(Tier.OWNER, perms.resolve("owner-user", List.of(), false));
        assertEquals(Tier.NONE, perms.resolve("u", List.of("owner-user"), false));
    }

    @Test
    void tiersAreOrdered() {
        assertTrue(Tier.OWNER.atLeast(Tier.ADMIN));
        assertTrue(Tier.ADMIN.atLeast(Tier.HELPER));
        assertFalse(Tier.HELPER.atLeast(Tier.ADMIN));
        assertFalse(Tier.NONE.atLeast(Tier.HELPER));
    }
}
