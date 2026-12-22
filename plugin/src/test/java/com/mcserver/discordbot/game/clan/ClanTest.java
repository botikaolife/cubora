package com.mcserver.discordbot.game.clan;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.clan.ClanBook.Clan;
import com.mcserver.discordbot.game.clan.ClanBook.Flag;
import com.mcserver.discordbot.game.clan.ClanBook.Member;
import com.mcserver.discordbot.game.clan.ClanBook.Role;
import com.mcserver.discordbot.game.clan.ClanBook.Sort;
import com.mcserver.discordbot.game.clan.ClanStore.Result;
import com.mcserver.discordbot.game.clan.ClanStore.Status;
import com.mcserver.discordbot.game.economy.EconomyStore;
import com.mcserver.discordbot.game.util.Money;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class ClanTest {

    private final UUID a = UUID.randomUUID();
    private final UUID b = UUID.randomUUID();
    private final UUID c = UUID.randomUUID();
    private final Database db = Database.openInMemory();
    private final EconomyStore economy = new EconomyStore(db);
    private final ClanStore store = new ClanStore(db, economy);

    @AfterEach
    void close() {
        db.close();
    }

    private long wolves() {
        Result r = store.create("Wolves", "WLF", a, "A", 0, 10);
        assertEquals(Status.OK, r.status());
        return r.value();
    }

    private long total(long clan) {
        Long bank = db.queryOne("SELECT bank FROM mc_clans WHERE id = ?", r -> r.getLong(1), clan);
        return bank + economy.find(a) + (economy.find(b) == null ? 0 : economy.find(b));
    }

    @Test
    void namesTagsAndLevels() {
        assertTrue(ClanRules.validName("Red_Wolves-1"));
        assertFalse(ClanRules.validName("ab") || ClanRules.validName("has space") || ClanRules.validName("§cRed") || ClanRules.validName(null));
        assertFalse(ClanRules.validTag("A") || ClanRules.validTag("TOOLONG") || ClanRules.validTag("a-b"));
        assertEquals("REDW", ClanRules.defaultTag("Red_Wolves"));
        assertNull(ClanRules.defaultTag("__-"));
        assertEquals(1, ClanRules.level(0, 20));
        assertEquals(1, ClanRules.level(99, 20));
        for (int level = 2; level <= 20; level++) {
            assertEquals(level, ClanRules.level(ClanRules.startOf(level), 20));
            assertEquals(level - 1, ClanRules.level(ClanRules.startOf(level) - 1, 20));
        }
        assertEquals(20, ClanRules.level(Long.MAX_VALUE, 20));
        assertEquals(23, ClanRules.members(20, 1, 4));
        assertEquals(1, ClanRules.homes(1, 5, 5));
        assertEquals(2, ClanRules.homes(1, 5, 6));
        assertEquals(1, ClanRules.homes(1, 0, 20));
        assertEquals(0, ClanRules.homes(0, 5, 20), "switched off stays off");
    }

    @Test
    void foundingChecksNameTagPlayerAndMoneyAndARefusalCostsNothing() {
        economy.ensureAccount(a, 1000);
        assertEquals(Status.NO_MONEY, store.create("Wolves", "WLF", a, "A", 2000, 1).status());
        assertEquals(Status.OK, store.create("Wolves", "WLF", a, "A", 600, 1).status());
        assertEquals(400, economy.find(a));
        assertEquals(Status.NAME_TAKEN, store.create("WOLVES", "XX", b, "B", 0, 2).status());
        assertEquals(Status.TAG_TAKEN, store.create("Bears", "wlf", b, "B", 0, 2).status());
        assertEquals(Status.IN_A_CLAN, store.create("Bears", "BR", a, "A", 100, 2).status());
        assertEquals(400, economy.find(a));
    }

    @Test
    void everythingSurvivesARestart() {
        long id = wolves();
        store.member(id, new Member(b, "B", Role.MEMBER), 20);
        store.home(id, "home", "1;2;3;0;0;world");
        store.describe(id, "We howl", "open,officerbank");
        store.progress(id, 150, 2);
        store.progress(id, 50, 0);
        store.transfer(id, new Member(a, "A", Role.OFFICER), new Member(b, "B", Role.LEADER), 30);
        Clan w = store.load().of(b);
        assertEquals("B", w.leader().name());
        assertEquals(Role.OFFICER, w.member(a).role());
        assertEquals("We howl", w.description);
        assertTrue(w.is(Flag.OPEN) && w.is(Flag.OFFICER_BANK) && !w.is(Flag.FRIENDLY_FIRE));
        assertEquals("open,officerbank", ClanStore.flags(w));
        assertEquals(200, w.xp);
        assertEquals(2, w.kills);
        assertEquals("1;2;3;0;0;world", w.homes.get("home"));
        assertEquals("A", w.members().iterator().next().name(), "the order they joined in stays");
        store.leave(a);
        assertNull(store.load().of(a));
    }

    @Test
    void bankMovesMoneyOnceAndChecksTheRoleThatIsStored() {
        long id = wolves();
        economy.ensureAccount(a, 1000);
        economy.ensureAccount(b, 1000);
        store.member(id, new Member(b, "B", Role.OFFICER), 20);
        assertEquals(700, store.deposit(id, b, "B", 700, 1).value());
        assertEquals(Status.NO_MONEY, store.deposit(id, b, "B", 700, 1).status());
        assertEquals(Status.NOT_ALLOWED, store.withdraw(id, b, "B", 100, 1).status(), "officers may not by default");
        store.describe(id, "", "officerbank");
        assertEquals(600, store.withdraw(id, b, "B", 100, 1).value());
        assertEquals(Status.NO_MONEY, store.withdraw(id, a, "A", 601, 1).status());
        store.member(id, new Member(b, "B", Role.MEMBER), 20);
        assertEquals(Status.NOT_ALLOWED, store.withdraw(id, b, "B", 1, 1).status());
        store.leave(b);
        assertEquals(Status.NOT_ALLOWED, store.deposit(id, b, "B", 1, 1).status(), "kicked meanwhile");
        assertEquals(Status.NOT_ALLOWED, store.withdraw(id, a, "A", -5, 1).status());
        assertEquals(2000, total(id), "no money made or lost");
        assertEquals("withdraw", store.log(id, 1, 0).get(0).action());
    }

    @Test
    void disbandingPaysTheLeaderFreesTheNameAndCanBeUndone() {
        long id = wolves();
        economy.ensureAccount(a, 1000);
        store.member(id, new Member(b, "B", Role.OFFICER), 20);
        store.member(id, new Member(c, "C", Role.MEMBER), 21);
        store.progress(id, 500, 3);
        store.deposit(id, a, "A", 400, 30);
        assertEquals(400, store.disband(id, "A", 40).value());
        assertEquals(1000, economy.find(a));
        assertNull(store.load().find("Wolves"));

        long other = store.create("Wolves", "WLF", a, "A", 0, 41).value();
        assertEquals(Status.NAME_TAKEN, store.restore("Wolves", "staff", 42).status());
        store.rename(other, "Bears", "BR");
        assertEquals(id, store.restore("wolves", "staff", 43).value());
        ClanBook book = store.load();
        Clan back = book.byId(id);
        assertEquals("B", back.leader().name(), "A leads another clan now, so the officer takes over");
        assertEquals(2, back.members().size());
        assertEquals(500, back.xp);
        assertEquals(0, back.bank);
        assertEquals("Bears", book.of(a).name);
        assertEquals(Status.GONE, store.restore("Wolves", "staff", 44).status());
    }

    @Test
    void aFullWalletStopsTheDisbandInsteadOfLosingTheBank() {
        long id = wolves();
        economy.ensureAccount(a, 1000);
        store.deposit(id, a, "A", 1000, 1);
        economy.set(a, Money.MAX_CENTS, "test", "");
        assertEquals(Status.FULL, store.disband(id, "A", 2).status());
        assertNotNull(store.load().byId(id));
        assertEquals(1000, store.load().byId(id).bank);
    }

    @Test
    void onlyLongEndedClansAndOldLogLinesArePruned() {
        long live = wolves();
        long gone = store.create("Bears", "BR", b, "B", 0, 10).value();
        store.disband(gone, "B", 100);
        store.prune(100, 5);
        assertEquals(2, (int) db.queryOne("SELECT COUNT(*) FROM mc_clans", r -> r.getInt(1)), "not old enough");
        store.prune(101, 5);
        assertEquals(1, (int) db.queryOne("SELECT COUNT(*) FROM mc_clans", r -> r.getInt(1)));
        assertTrue(store.log(gone, 10, 0).isEmpty());
        assertEquals(1, store.log(live, 10, 0).size());
        store.prune(101, 11);
        assertTrue(store.log(live, 10, 0).isEmpty());
        assertNotNull(store.load().byId(live));
        assertTrue(store.create("Foxes", "FX", b, "B", 0, 200).value() > gone, "an id is never used again");
    }

    @Test
    void rankingAndLookingUp() {
        ClanBook book = new ClanBook();
        Clan x = book.add(new Clan(1, "Xen", "ONE"));
        Clan y = book.add(new Clan(2, "ONE", "YY"));
        x.xp = 10;
        y.bank = 5;
        book.put(y, new Member(a, "A", Role.LEADER));
        assertEquals(y, book.find("one"), "a name goes before a tag");
        assertEquals(y, book.find("yy"));
        assertEquals(x, book.ranked(Sort.LEVEL).get(0));
        assertEquals(y, book.ranked(Sort.BANK).get(0));
        assertEquals(y, book.ranked(Sort.MEMBERS).get(0));
        assertEquals(x, book.ranked(Sort.KILLS).get(0), "a tie goes to the clan with more XP");
        assertEquals("YY", book.tagOf(a));
        assertEquals("", book.tagOf(b));
        book.disband(y);
        assertNull(book.of(a));
    }
}
