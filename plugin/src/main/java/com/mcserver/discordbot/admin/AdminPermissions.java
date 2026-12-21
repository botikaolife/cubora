package com.mcserver.discordbot.admin;

import java.util.Collection;
import java.util.Set;

/**
 * Turns "who is this Discord user" into a {@link Tier}. Pure logic (no JDA, no Bukkit) so it is unit tested.
 * Default deny: with empty config only Discord Administrators get in (tier ADMIN, never OWNER).
 */
public final class AdminPermissions {

    private final Set<String> helperRoleIds;
    private final Set<String> adminRoleIds;
    private final Set<String> ownerUserIds;

    public AdminPermissions(Set<String> helperRoleIds, Set<String> adminRoleIds, Set<String> ownerUserIds) {
        this.helperRoleIds = Set.copyOf(helperRoleIds);
        this.adminRoleIds = Set.copyOf(adminRoleIds);
        this.ownerUserIds = Set.copyOf(ownerUserIds);
    }

    public Tier resolve(String userId, Collection<String> roleIds, boolean discordAdministrator) {
        if (userId != null && ownerUserIds.contains(userId)) return Tier.OWNER;
        Tier best = discordAdministrator ? Tier.ADMIN : Tier.NONE;
        for (String roleId : roleIds) {
            if (adminRoleIds.contains(roleId)) return Tier.ADMIN;
            if (helperRoleIds.contains(roleId) && !best.atLeast(Tier.HELPER)) best = Tier.HELPER;
        }
        return best;
    }
}
