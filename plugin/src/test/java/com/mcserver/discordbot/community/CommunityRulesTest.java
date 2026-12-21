package com.mcserver.discordbot.community;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CommunityRulesTest {

    @Test
    void handingOutARoleNeedsManageRolesAndAHigherRank() {
        assertEquals(null, CommunityRules.assignProblem(true, true));
        assertTrue(CommunityRules.assignProblem(false, true).contains("Manage Roles"));
        assertTrue(CommunityRules.assignProblem(true, false).contains("highest role"));
        assertTrue(CommunityRules.assignProblem(false, false).contains("Manage Roles"));
    }

    @Test
    void repliesAreCutOnlyOverTheLimit() {
        String exact = "a".repeat(2000);
        assertEquals(exact, CommunityRules.fit(exact));
        assertEquals("a".repeat(1997) + "...", CommunityRules.fit(exact + "a"));
    }

    @Test
    void aSurrogatePairIsNeverSplit() {
        String text = "a".repeat(1996) + "\uD83D\uDE00" + "b".repeat(10);
        assertEquals("a".repeat(1996) + "...", CommunityRules.fit(text));
    }
}
