package com.mcserver.discordbot.cross;

import com.mcserver.discordbot.cross.RankSyncStore.Kind;
import com.mcserver.discordbot.cross.SyncRule.Direction;
import com.mcserver.discordbot.cross.SyncRule.State;
import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.audit.AuditLog;
import com.mcserver.discordbot.game.mod.AppealDesk;
import com.mcserver.discordbot.game.mod.AppealStore;
import com.mcserver.discordbot.game.mod.ModService;
import com.mcserver.discordbot.game.mod.ModStore;
import com.mcserver.discordbot.game.mod.Sanction;
import com.mcserver.discordbot.game.mod.SanctionStore;
import com.mcserver.discordbot.game.staff.WhitelistStore;
import com.mcserver.discordbot.linking.LinkStore;
import com.mcserver.discordbot.util.ModerationStore;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CrossStoresTest {

    private final Database db = Database.openInMemory();
    private final UUID steve = UUID.randomUUID();
    private final UUID alex = UUID.randomUUID();

    @AfterEach
    void close() {
        db.close();
    }

    private static LinkStore.Policy policy(boolean open, long cooldown) {
        return new LinkStore.Policy() {
            @Override public boolean open() { return open; }
            @Override public long relinkCooldownSeconds() { return cooldown; }
        };
    }

    @Test
    void linkHistoryCooldownAndStaffUnlinkWorkTogether() {
        LinkStore links = new LinkStore(db);
        links.setPolicy(policy(true, 3600));
        links.recordPlayer(steve, "Steve");
        links.recordPlayer(alex, "Alex");
        assertTrue(links.redeemFromDiscord(links.createLinkCode(steve), "1").ok());
        LinkStore.Redeemed moved = links.redeemFromDiscord(links.createLinkCode(alex), "1");
        assertEquals(LinkStore.Outcome.COOLDOWN, moved.outcome());
        assertTrue(moved.waitSeconds() > 3500);
        assertEquals(steve, links.getUuidByDiscordId("1"), "a refused link changes nothing");
        assertEquals(LinkStore.Outcome.COOLDOWN, links.redeemFromMinecraft(links.createDiscordCode("2"), steve, "Steve").outcome());

        links.staffUnlink(steve, "Admin");
        assertNull(links.getUuidByDiscordId("1"));
        assertTrue(links.redeemFromDiscord(links.createLinkCode(alex), "1").ok(), "staff unlinking ends the wait");
        assertEquals(List.of("LINK", "STAFF_UNLINK", "LINK"), links.historyOf("1", 10).stream().map(LinkStore.HistoryRow::action).toList());
        assertEquals("Admin", links.history(steve, 1).get(0).actor());
        assertTrue(links.linkedAt(alex) > 0);
        assertEquals(0, links.linkedAt(steve));
    }

    @Test
    void replacedLinksAreRecordedForTheAccountThatLostIt() {
        LinkStore links = new LinkStore(db);
        links.redeemFromDiscord(links.createLinkCode(steve), "1");
        links.redeemFromDiscord(links.createLinkCode(steve), "2");
        assertEquals("REPLACED", links.historyOf("1", 1).get(0).action());
        assertEquals("LINK", links.historyOf("2", 1).get(0).action());
        links.redeemFromDiscord(links.createLinkCode(steve), "2");
        assertEquals(List.of("LINK", "LINK"), links.historyOf("2", 5).stream().map(LinkStore.HistoryRow::action).toList(), "linking the same pair replaces nobody");
    }

    @Test
    void closedLinkingRefusesCodesUnlinkingDropsThemAndRequestsAreLimited() {
        LinkStore links = new LinkStore(db);
        String code = links.createLinkCode(steve);
        links.setPolicy(policy(false, 0));
        assertEquals(LinkStore.Outcome.CLOSED, links.redeemFromDiscord(code, "1").outcome());
        links.setPolicy(policy(true, 0));
        links.redeemFromDiscord(code, "1");
        String again = links.createLinkCode(steve);
        String fromDiscord = links.createDiscordCode("1");
        links.unlink(steve);
        assertEquals(LinkStore.Outcome.BAD_CODE, links.redeemFromDiscord(again, "1").outcome(), "an old code can't bring the link back");
        assertEquals(LinkStore.Outcome.BAD_CODE, links.redeemFromMinecraft(fromDiscord, steve, "Steve").outcome());
        for (int i = 0; i < 5; i++) assertTrue(links.mayIssueCode("1"));
        assertFalse(links.mayIssueCode("1"));
        assertTrue(links.mayIssueCode("2"));
    }

    @Test
    void privacyStartsCautiousAndKeepsTheUnansweredBalance() {
        AccountStore store = new AccountStore(db);
        assertEquals(AccountStore.Privacy.DEFAULT, store.privacy(steve));
        assertFalse(store.privacy(steve).showsBalance() || store.privacy(steve).hidesBalance());
        store.setPrivacy(steve, new AccountStore.Privacy(false, true, null));
        assertNull(store.privacy(steve).balance());
        store.setPrivacy(steve, new AccountStore.Privacy(true, true, false));
        assertTrue(store.privacy(steve).hidesBalance());
    }

    @Test
    void rankStateRemembersWhoGaveTheRoleAndFindsUnlinkedPlayers() {
        LinkStore links = new LinkStore(db);
        links.redeemFromDiscord(links.createLinkCode(steve), "1");
        RankSyncStore store = new RankSyncStore(db);
        assertTrue(store.add("g", Kind.RANK, "vip", "role", Direction.BOTH));
        assertFalse(store.add("g", Kind.RANK, "vip", "other", Direction.BOTH), "a rank is connected once");
        assertFalse(store.add("g", Kind.TEAM, "red", "role", Direction.BOTH), "a role is connected once");
        long id = store.mappings("g").get(0).id();
        assertNull(store.state(id, steve));
        store.saveState(id, steve, "1", new State(true, false, true));
        store.gaveRole(id, steve);
        store.saveState(id, steve, "1", new State(true, true, true));
        assertEquals(new State(true, true, true), store.state(id, steve));
        assertTrue(store.orphans().isEmpty());
        links.unlink(steve);
        RankSyncStore.Orphan orphan = store.orphans().get(0);
        assertTrue(orphan.gaveRole() && orphan.member());
        assertEquals("1", orphan.discordId());
        store.saveState(id, steve, "1", new State(true, false, false));
        assertFalse(store.orphans().get(0).gaveRole(), "a role taken away by hand is no longer ours");
        assertFalse(store.remove("other", id), "another server can't remove it");
        assertTrue(store.remove("g", id));
        assertNull(store.state(id, steve));
        store.addPermission("g", "role", "minecord.homes.5");
        store.addPermission("g", "role", "minecord.homes.5");
        assertEquals(1, store.permissions().size());
        assertTrue(store.removePermission("g", "role", "minecord.homes.5"));
    }

    @Test
    void aCopiedPunishmentIsNeverCopiedBackAndEndsWithItsCase() {
        SanctionStore sanctions = new SanctionStore(db);
        MirrorStore mirrors = new MirrorStore(db);
        Cursors cursors = new Cursors(db);
        long old = sanctions.add(steve, "Steve", null, "console", Sanction.BAN, "old", 1, null);
        assertEquals(old, cursors.get("c", "SELECT MAX(id) FROM mc_sanctions"), "history from before is not replayed");
        sanctions.add(steve, "Steve", null, "console", Sanction.KICK, "kick", 5, null);
        long fromDiscord = sanctions.add(steve, "Steve", null, "discord:mod", Sanction.BAN, "x", 10, null);
        mirrors.add(false, "BAN", "g", "1", steve, fromDiscord, 10);
        long own = sanctions.add(steve, "Steve", alex, "Alex", Sanction.BAN, "y", 11, 100L);
        List<MirrorStore.McCase> rows = mirrors.after("BAN", old);
        assertEquals(List.of(fromDiscord, own), rows.stream().map(MirrorStore.McCase::id).toList(), "kicks are not copied");
        assertEquals(alex, rows.get(1).actor());
        assertEquals(100L, rows.get(1).expiresAt());
        assertTrue(mirrors.cameFromDiscord("BAN", fromDiscord));
        assertFalse(mirrors.cameFromDiscord("BAN", own) || mirrors.cameFromDiscord("MUTE", fromDiscord));
        mirrors.add(true, "BAN", "g", "1", steve, own, 11);
        assertTrue(mirrors.active("BAN", own, 50));
        assertFalse(mirrors.active("BAN", own, 100), "a temporary ban ends");
        assertEquals(1, mirrors.openOnDiscord().size(), "only copies on Discord are lifted there");
        assertEquals(2, mirrors.openFor("BAN", "g", "1").size());
        mirrors.lifted(mirrors.openOnDiscord().get(0).id(), 101);
        assertTrue(mirrors.openOnDiscord().isEmpty());
    }

    @Test
    void onlyKnownModeratorsReachTheSync() {
        ModerationStore cases = new ModerationStore(db);
        List<ModerationStore.Action> seen = new ArrayList<>();
        cases.onAction(seen::add);
        cases.addEntry("g", "1", "MUTE", "AutoMod: spam (5m)", "AutoMod");
        cases.addEntry("g", "1", "BAN", "copied", "Minecraft sync");
        assertTrue(seen.isEmpty(), "automatic and copied cases are not mirrored");
        cases.addEntry("g", "1", "MUTE", "rude (5m)", "mod", "99", 300L);
        assertEquals(new ModerationStore.Action("g", "1", "MUTE", "rude (5m)", "99", 300L), seen.get(0));
        assertEquals(3, cases.recentCases("g", "1", 10).size());
        cases.onAction(a -> { throw new IllegalStateException("sync broke"); });
        assertEquals(4, cases.addEntry("g", "1", "BAN", "r", "mod", "99", null).size(), "the case is stored anyway");
    }

    @Test
    void appealsUseTheSameDeskOnBothSides() {
        SanctionStore sanctions = new SanctionStore(db);
        ModService mod = new ModService(new ModStore(db));
        AppealDesk desk = new AppealDesk(new AppealStore(db), mod, sanctions);
        long now = CrossContext.now();
        long ban = sanctions.add(steve, "Steve", null, "console", Sanction.BAN, "grief", now, null);
        AppealStore.CaseRef ref = AppealStore.parse("B" + ban);
        assertNotNull(desk.submit(alex, "Alex", ref, "please", now), "nobody appeals another player's case");
        assertNull(desk.submit(steve, "Steve", ref, "please", now));
        assertNotNull(desk.submit(steve, "Steve", ref, "again", now));
        long id = desk.store().open().get(0).id();
        assertNotNull(desk.decide(id, true, "Admin", null, now));
        assertNull(desk.decide(id, false, "Other", null, now), "decided once");
        assertNull(sanctions.activeBan(steve, now), "accepting lifts the ban");
    }

    @Test
    void notificationsAreQueuedOnceAndGivenUpAfterThreeTries() {
        NotifyStore store = new NotifyStore(db);
        assertNull(store.choice("1", NotifyKind.MAIL));
        store.choose("1", NotifyKind.MAIL, true);
        store.choose("1", NotifyKind.MAIL, false);
        assertEquals(Boolean.FALSE, store.choice("1", NotifyKind.MAIL));
        assertTrue(store.enqueue("1", NotifyKind.MAIL, "mail:1", "a", 1000));
        assertFalse(store.enqueue("1", NotifyKind.MAIL, "mail:1", "a", 1000));
        assertTrue(store.enqueue("2", NotifyKind.MAIL, "mail:1", "a", 1000), "someone else has their own");
        for (int i = 0; i < 3; i++) {
            assertEquals(1, store.waiting("1", 10).size());
            store.failed(store.waiting("1", 10), 1001);
        }
        assertTrue(store.waiting("1", 10).isEmpty());
        assertEquals(List.of("2"), store.waitingUsers());
        store.sent(store.waiting("2", 10), 1002);
        store.prune(1003);
        assertFalse(store.enqueue("2", NotifyKind.MAIL, "mail:1", "a", 1003), "sent ones are remembered");
        store.saveSettings("1", new NotifyStore.Settings(false, 22, 0));
        assertEquals(new NotifyStore.Settings(false, 22, 0), store.settings("1"));
        store.saveSettings("1", new NotifyStore.Settings(true, null, null));
        assertEquals(NotifyStore.Settings.DEFAULT, store.settings("1"));
    }

    @Test
    void everyFeedReadsItsTableAndEscapesNames() {
        FeedStore feeds = new FeedStore(db);
        Cursors cursors = new Cursors(db);
        for (FeedKind kind : FeedKind.values()) {
            for (String source : FeedStore.sources(kind)) {
                assertEquals(0, cursors.get("feed." + source, FeedStore.endSql(source)));
                assertTrue(feeds.after(source, 0, "$").isEmpty(), source);
            }
            feeds.set("g", kind, "1");
            feeds.set("g", kind, "2");
        }
        assertEquals(FeedKind.values().length, feeds.routes().size());
        feeds.set("g", FeedKind.AUCTIONS, null);
        assertEquals(FeedKind.values().length - 1, feeds.routes().size());

        new SanctionStore(db).add(steve, "_Steve_", null, "console", Sanction.BAN, "x-ray", 10, null);
        String line = feeds.after("sanctions", 0, "$").get(0).text();
        assertTrue(line.contains("\\_Steve\\_") && line.contains("banned") && line.contains("case B1"), line);
        db.update("INSERT INTO mc_achievements(uuid, id, unlocked_at) VALUES (?, 'quester', 5)", steve.toString());
        assertTrue(feeds.after("achievements", 0, "$").get(0).text().contains("Quester"));
        db.update("INSERT INTO mc_auctions(seller_uuid, seller_name, item, summary, kind, price, status, created_at, expires_at)"
                + " VALUES (?, 'Steve', 'x', '1x Diamond', 'FIXED', 500, 'ACTIVE', 5, 50)", steve.toString());
        assertTrue(feeds.after("auctions", 0, "$").get(0).text().contains("on sale for"));
        db.update("INSERT INTO mc_bounties(target_uuid, target_name, setter_uuid, setter_name, amount, status, created_at)"
                + " VALUES (?, 'Alex', ?, 'Steve', 500, 'OPEN', 5)", alex.toString(), steve.toString());
        assertTrue(feeds.after("bounties", 0, "$").get(0).text().contains("Alex"));
        new AuditLog(db).write("Admin", "vanish", "Steve", "", 5);
        assertTrue(feeds.after("staff_actions", 0, "$").get(0).text().contains("vanish"));
        new WhitelistStore(db).request(steve, "Steve", 5);
        assertEquals(1, feeds.after("whitelist", 0, "$").size());
    }

    @Test
    void whitelistRequestsAreDecidedOnceByUuidAndPaymentsAddUp() {
        WhitelistStore store = new WhitelistStore(db);
        store.request(steve, "Steve", 5);
        assertNull(store.decide(alex, true, "Admin", 6));
        assertEquals("Steve", store.decide(steve, true, "Admin", 6).name());
        assertNull(store.decide(steve, false, "Other", 7), "a second press changes nothing");
        PaymentStore payments = new PaymentStore(db);
        payments.add("1", steve, alex, 100, 1000);
        payments.add("1", steve, alex, 50, 2000);
        assertEquals(150, payments.paidSince(steve, 500));
        assertEquals(50, payments.paidSince(steve, 1000));
        assertEquals(0, payments.paidSince(alex, 0));
    }
}
