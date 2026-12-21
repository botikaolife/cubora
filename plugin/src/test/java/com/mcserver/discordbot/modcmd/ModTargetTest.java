package com.mcserver.discordbot.modcmd;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;

class ModTargetTest {
    private static final String A = "123456789012345678", B = "987654321098765432";

    @Test void firstWordMentionOrId() {
        assertEquals(A, ModTarget.first(new String[]{"<@" + A + ">", "spam"}));
        assertEquals(A, ModTarget.first(new String[]{"<@!" + A + ">"}));
        assertEquals(A, ModTarget.first(new String[]{A}));
    }
    @Test void aMentionLaterInTheLineIsNotTheTarget() {
        assertNull(ModTarget.first(new String[]{"spam", "<@" + A + ">"}));
        assertEquals(B, ModTarget.first(new String[]{B, "see", "<@" + A + ">"}));
    }
    @Test void notATargetGivesNull() {
        assertNull(ModTarget.first(new String[]{}));
        assertNull(ModTarget.first(null));
        assertNull(ModTarget.first(new String[]{"12345"}));
        assertNull(ModTarget.first(new String[]{"<@&" + A + ">"}));
        assertNull(ModTarget.first(new String[]{"<#" + A + ">"}));
        assertNull(ModTarget.first(new String[]{A + "x"}));
    }
    @Test void idsStopAtTheFirstReasonWord() {
        ModTarget.Ids r = ModTarget.ids(new String[]{A, B, "raid", "bots"});
        assertEquals(java.util.List.of(A, B), r.ids());
        assertEquals(2, r.reasonStart());
    }
    @Test void idsDropRepeatsAndCountThem() {
        ModTarget.Ids r = ModTarget.ids(new String[]{A, B, A, "x"});
        assertEquals(java.util.List.of(A, B), r.ids());
        assertEquals(1, r.repeats());
        assertEquals(3, r.reasonStart());
    }
    @Test void idsAcceptMentionsAndHaveNoReasonWhenAllWordsAreIds() {
        ModTarget.Ids r = ModTarget.ids(new String[]{"<@" + A + ">", B});
        assertEquals(java.util.List.of(A, B), r.ids());
        assertEquals(2, r.reasonStart());
    }
    @Test void noIdsAtAll() {
        assertTrue(ModTarget.ids(new String[]{"hello"}).ids().isEmpty());
    }
}
