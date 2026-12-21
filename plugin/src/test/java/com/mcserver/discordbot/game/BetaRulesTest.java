package com.mcserver.discordbot.game;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mcserver.discordbot.game.admin.AdminRules;
import com.mcserver.discordbot.game.blocklog.RollbackRules;
import com.mcserver.discordbot.game.chat.ChatFilterRules;
import com.mcserver.discordbot.game.chat.ChatFormat;
import com.mcserver.discordbot.game.chat.VisualsListener;
import com.mcserver.discordbot.game.claim.ClaimRules;
import com.mcserver.discordbot.game.mod.AppealStore;
import com.mcserver.discordbot.game.mod.Sanction;
import com.mcserver.discordbot.game.report.ReportCommands;
import com.mcserver.discordbot.game.social.SocialRules;
import com.mcserver.discordbot.game.staff.StaffRules;
import com.mcserver.discordbot.game.util.Toggles;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Pure rules of the BETA-02 and BETA-03 modules. */
class BetaRulesTest {

    @Test
    void adminRulesParseGameModesAndSpeeds() {
        assertEquals("CREATIVE", AdminRules.gameMode("c"));
        assertEquals("SURVIVAL", AdminRules.gameMode("0"));
        assertEquals("SPECTATOR", AdminRules.gameMode("Spectator"));
        assertNull(AdminRules.gameMode("hardcore"));
        assertEquals(0.2f, AdminRules.speed("2"));
        assertEquals(1.0f, AdminRules.speed("10"));
        assertNull(AdminRules.speed("0"));
        assertNull(AdminRules.speed("11"));
        assertNull(AdminRules.speed("fast"));
        assertEquals("adminutils.fly", AdminRules.key("fly"));
        assertEquals("minecord.adminutils.heal.others", AdminRules.othersPermission("heal"));
    }

    @Test
    void togglesExplainHowToTurnAFeatureOnOnlyToManagers() {
        assertEquals("/fly is turned off on this server.", Toggles.refusal("/fly", "adminutils.fly", false));
        assertTrue(Toggles.refusal("/fly", "adminutils.fly", true).endsWith("/settings set adminutils.fly on."));
    }

    @Test
    void nicknamesAreCheckedAndColoured() {
        assertTrue(SocialRules.nick("Steve_2", 16, false).ok());
        assertFalse(SocialRules.nick("ab", 16, false).ok());
        assertFalse(SocialRules.nick("way_too_long_nickname", 16, false).ok());
        assertFalse(SocialRules.nick("bad name", 16, false).ok());
        assertFalse(SocialRules.nick("&cRed", 16, false).ok(), "colours need permission");
        SocialRules.Nick red = SocialRules.nick("&cRedName", 16, true);
        assertTrue(red.ok());
        assertEquals("RedName", SocialRules.strip(red.value()));
        assertEquals("\u00a7cRedName", SocialRules.colour(red.value()));
        assertEquals("hi there", SocialRules.message(new String[] {"bob", "hi", "there"}, 1));
        assertNull(SocialRules.message(new String[] {"bob"}, 1));
    }

    @Test
    void chatFilterCensorsLowersAndBlocks() {
        ChatFilterRules.Checks all = new ChatFilterRules.Checks(true, List.of("darn"), true, 70, true, true, 10);
        ChatFilterRules.Verdict v = ChatFilterRules.check("well DARN it", all, null, 0);
        assertFalse(v.blocked());
        assertEquals("well **** it", v.text());
        assertEquals("stop shouting please", ChatFilterRules.check("STOP SHOUTING PLEASE", all, null, 0).text());
        assertEquals("OK", ChatFilterRules.check("OK", all, null, 0).text(), "short messages are not shouting");
        assertTrue(ChatFilterRules.check("join play.example.com now", all, null, 0).blocked());
        assertTrue(ChatFilterRules.check("see https://x.y", all, null, 0).blocked());
        ChatFilterRules.Last last = new ChatFilterRules.Last("hello", 1_000);
        assertTrue(ChatFilterRules.check("Hello", all, last, 5_000).blocked(), "repeat within 10s");
        assertFalse(ChatFilterRules.check("Hello", all, last, 12_000).blocked());
        assertTrue(ChatFilterRules.check("other", all, last, 1_200).blocked(), "too fast");
        ChatFilterRules.Checks none = new ChatFilterRules.Checks(false, List.of("darn"), false, 70, false, false, 10);
        assertEquals("DARN www.x.com", ChatFilterRules.check("DARN www.x.com", none, last, 1_001).text());
    }

    @Test
    void chatFormatFillsTokensAndKeepsPlayerTextFromBecomingFormatCodes() {
        String line = ChatFormat.render("&7{rank}&f{name}&7: &f{message}", "Alex", "VIP", "world", "&chi", false);
        assertEquals("\u00a77[VIP] \u00a7fAlex\u00a7r\u00a77: \u00a7f&chi", line);
        assertEquals("\u00a77\u00a7fAlex\u00a7r\u00a77: \u00a7f\u00a7chi", ChatFormat.render("&7{rank}&f{name}&7: &f{message}", "Alex", "", "w", "&chi", true));
        assertTrue(ChatFormat.render("{name}", "A", null, "w", "x", false).endsWith(" x"), "a format without {message} still shows it");
        assertTrue(ChatFormat.shout("!hello"));
        assertFalse(ChatFormat.shout("!"));
        assertEquals("\u00a7a3/20 Bob\nline", VisualsListener.fill("&a{online}/{max} {player}|line", 3, 20, "Bob"));
    }

    @Test
    void staffLevelsAndRestartWarnings() {
        assertEquals(3, StaffRules.level(p -> p.equals("minecord.staff.level.3") || p.equals("minecord.staff.level.1")));
        assertEquals(0, StaffRules.level(p -> false));
        assertTrue(StaffRules.outranks(true, false, 0, 10), "console always");
        assertFalse(StaffRules.outranks(false, true, 10, 0), "never yourself");
        assertFalse(StaffRules.outranks(false, false, 2, 2));
        assertTrue(StaffRules.outranks(false, false, 3, 2));
        assertTrue(StaffRules.outranks(false, false, 0, 0));
        assertTrue(StaffRules.warnNow(90, 90));
        assertTrue(StaffRules.warnNow(60, 90));
        assertFalse(StaffRules.warnNow(59, 90));
    }

    @Test
    void sanctionsKnowWhenTheyAreActive() {
        UUID id = UUID.randomUUID();
        Sanction perm = new Sanction(1, id, "Bob", "Mod", Sanction.BAN, "grief", 100, null, null, null);
        Sanction temp = new Sanction(2, id, "Bob", "Mod", Sanction.BAN, "grief", 100, 200L, null, null);
        Sanction lifted = new Sanction(3, id, "Bob", "Mod", Sanction.BAN, "grief", 100, null, 150L, "Admin");
        Sanction kick = new Sanction(4, id, "Bob", "Mod", Sanction.KICK, "spam", 100, null, null, null);
        assertTrue(perm.activeAt(1_000_000));
        assertTrue(temp.activeAt(199));
        assertFalse(temp.activeAt(200));
        assertFalse(lifted.activeAt(160));
        assertFalse(kick.activeAt(100));
        assertTrue(perm.joinMessage(150).contains("permanently"));
        assertTrue(perm.joinMessage(150).contains("Case B1"));
        assertTrue(lifted.line(200).contains("lifted by Admin"));
    }

    @Test
    void appealCaseReferencesParse() {
        assertEquals(new AppealStore.CaseRef(true, 12), AppealStore.parse("b12"));
        assertEquals(new AppealStore.CaseRef(false, 7), AppealStore.parse("7"));
        assertEquals(new AppealStore.CaseRef(false, 7), AppealStore.parse("P7"));
        assertEquals("B12", AppealStore.parse("B12").text());
        assertNull(AppealStore.parse("0"));
        assertNull(AppealStore.parse("x1"));
        assertNull(AppealStore.parse(""));
    }

    @Test
    void reportCooldown() {
        assertEquals(0, ReportCommands.cooldownLeft(null, 100, 60));
        assertEquals(30, ReportCommands.cooldownLeft(70L, 100, 60));
        assertEquals(0, ReportCommands.cooldownLeft(10L, 100, 60));
    }

    @Test
    void claimsProtectForEveryoneButOwnerTrustedAndBypass() {
        UUID owner = UUID.randomUUID();
        UUID friend = UUID.randomUUID();
        UUID stranger = UUID.randomUUID();
        Set<UUID> trusted = Set.of(friend);
        assertTrue(ClaimRules.mayBuild(owner, trusted, owner, false));
        assertTrue(ClaimRules.mayBuild(owner, trusted, friend, false));
        assertFalse(ClaimRules.mayBuild(owner, trusted, stranger, false));
        assertTrue(ClaimRules.mayBuild(owner, trusted, stranger, true));
        assertTrue(ClaimRules.mayBuild(null, null, stranger, false), "unclaimed land");
        assertFalse(ClaimRules.mayOpen(owner, trusted, Set.of(), stranger, false));
        assertTrue(ClaimRules.mayOpen(owner, trusted, Set.of("containers"), stranger, false));
        assertTrue(ClaimRules.underLimit(15, 16, false));
        assertFalse(ClaimRules.underLimit(16, 16, false));
        assertTrue(ClaimRules.underLimit(16, 16, true));
        assertTrue(ClaimRules.underLimit(999, -1, false));
        assertEquals(Set.of("pvp", "containers"), ClaimRules.parseFlags("pvp, CONTAINERS,nonsense"));
        assertEquals("containers,pvp", ClaimRules.flagText(List.of("pvp", "containers")));
        assertEquals("world:-1:2", ClaimRules.key("World", -1, 2));
    }

    @Test
    void rollbackNeverOverwritesLaterChanges() {
        assertEquals(RollbackRules.Step.RESTORE, RollbackRules.step("BREAK", "stone", "air", true));
        assertEquals(RollbackRules.Step.SKIP, RollbackRules.step("BREAK", "stone", "dirt", false));
        assertEquals(RollbackRules.Step.REMOVE, RollbackRules.step("PLACE", "tnt", "tnt", false));
        assertEquals(RollbackRules.Step.SKIP, RollbackRules.step("PLACE", "tnt", "stone", false));
        assertEquals(RollbackRules.Step.SKIP, RollbackRules.step("CONTAINER", "chest", "chest", false));
        assertEquals("oak_stairs", RollbackRules.material("minecraft:oak_stairs[facing=north]"));
        assertEquals("stone", RollbackRules.material("minecraft:stone"));
        assertTrue(RollbackRules.within(10, 10, 0, 0, 10));
        assertFalse(RollbackRules.within(11, 0, 0, 0, 10));
        assertTrue(RollbackRules.within(9999, 0, 0, 0, -1));
    }
}
