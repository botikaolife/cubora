package com.mcserver.discordbot.game.perm;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OwnerRankTest {

    @Test
    void theOwnerIsTheOneNameInTheSettingAndNobodyWhenItIsEmpty() {
        assertTrue(GroupsModule.isOwner("Steve", "steve"));
        assertFalse(GroupsModule.isOwner("Steve", "Alex"));
        assertFalse(GroupsModule.isOwner("", ""));
        assertFalse(GroupsModule.isOwner(null, "Steve"));
    }
}
