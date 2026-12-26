package com.mcserver.discordbot.game.login;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.login.LoginRules.Known;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class LoginTest {

    private static final UUID REAL = UUID.fromString("069a79f4-44e9-4726-a5be-fca90e38aaf5");

    @Test
    void aHashChecksThePasswordAndDoesNotShowIt() {
        String hash = PasswordHash.make("kisk\u00e9z 12", 1000);
        assertTrue(PasswordHash.matches("kisk\u00e9z 12", hash));
        assertTrue(PasswordHash.matches("kiske\u0301z 12", hash), "the same letter typed another way");
        assertFalse(PasswordHash.matches("kiskez 12", hash));
        assertFalse(hash.contains("kisk"));
        assertNotEquals(hash, PasswordHash.make("kisk\u00e9z 12", 1000), "salted");
        for (String broken : List.of("", "x", "pbkdf2-sha256$a$b$c", "md5$1$aa$bb", "pbkdf2-sha256$1000$!$!")) assertFalse(PasswordHash.matches("", broken), broken);
        assertTrue(PasswordHash.make("abc").startsWith("pbkdf2-sha256$600000$"));
    }

    @Test
    void aNameKeepsTheAccountItHadBefore() {
        UUID made = LoginRules.offlineId("bro");
        assertNull(LoginRules.before("bro", List.of(new Known(REAL, "other"))));
        assertEquals(REAL, LoginRules.before("bro", List.of(new Known(made, "bro"), new Known(REAL, "bro"))).uuid());
        assertEquals(made, LoginRules.before("bro", List.of(new Known(made, "bro"))).uuid());
        assertEquals("Bro", LoginRules.before("bro", List.of(new Known(REAL, "Bro"))).name());
        assertEquals(3, made.version());
    }

    @Test
    void easyPasswordsAreRefused() {
        assertNotNull(LoginRules.problem("short", "bro", 6));
        assertNotNull(LoginRules.problem("aaaaaaaa", "bro", 6));
        assertNotNull(LoginRules.problem("Botond", "botond", 6));
        assertNotNull(LoginRules.problem("abc".repeat(40), "bro", 6));
        assertNull(LoginRules.problem("blue horse", "bro", 6));
    }

    @Test
    void passwordsAreReadFromCommandsToo() {
        assertEquals("one two", LoginRules.typed("/login one two"));
        assertEquals("secret", LoginRules.typed("/register secret secret"));
        assertEquals("", LoginRules.typed("/login"));
        assertTrue(LoginRules.isLoginCommand("/cubora:login x"));
        assertTrue(LoginRules.isLoginCommand("/REGISTER x"));
        assertFalse(LoginRules.isLoginCommand("/home"));
        assertTrue(LoginRules.isRegister("/register x"));
        assertTrue(LoginRules.isRegister("register x"), "typed in the chat without the slash");
        assertFalse(LoginRules.isRegister("/login x"));
    }

    @Test
    void theConsoleNeverShowsWhatMayBeAPassword() {
        assertTrue(LoginRules.secret("bro issued server command: /login secret", n -> false));
        assertTrue(LoginRules.secret("bro issued server command: /Cubora:Register secret", n -> false));
        assertTrue(LoginRules.secret("bro issued server command: /password old new", n -> false));
        assertTrue(LoginRules.secret("bro issued server command: /lgoin secret", "bro"::equals), "a typo before logging in");
        assertFalse(LoginRules.secret("bro issued server command: /home", n -> false));
        assertFalse(LoginRules.secret("<bro> hello", "bro"::equals));
    }

    @Test
    void guessingTakesLongerAndLonger() {
        Tries tries = new Tries();
        for (int i = 0; i < 4; i++) assertFalse(tries.wrong("bro", 5, 100));
        assertEquals(0, tries.wait("bro", 100));
        assertTrue(tries.wrong("bro", 5, 100));
        assertEquals(60, tries.wait("bro", 100));
        assertEquals(0, tries.wait("bro", 160));
        assertEquals(0, tries.wait("other", 100));
        for (int i = 0; i < 5; i++) tries.wrong("bro", 5, 200);
        assertEquals(120, tries.wait("bro", 200));
        for (int i = 0; i < 500; i++) tries.wrong("bro", 5, 300);
        assertEquals(900, tries.wait("bro", 300));
        assertEquals(510, tries.clear("bro"));
        assertEquals(0, tries.wait("bro", 300));
    }

    @Test
    void aCodeIsForOneNameAndEnds() {
        Codes codes = new Codes();
        String code = codes.make("bro", 100);
        assertTrue(codes.matches("bro", " " + code.toLowerCase() + " ", 100));
        assertFalse(codes.matches("other", code, 100));
        assertFalse(codes.matches("bro", code, 100 + Codes.SECONDS));
        codes.used("bro");
        assertFalse(codes.waits("bro", 100));
    }

    @Test
    void thePasswordIsStoredByNameInAnyCase() {
        try (Database db = Database.openInMemory()) {
            LoginStore store = new LoginStore(db);
            assertNull(store.find("bro"));
            store.save(new LoginStore.Entry("Bro", REAL, "one"), 1);
            store.save(new LoginStore.Entry("Bro", REAL, "two"), 2);
            assertEquals(new LoginStore.Entry("Bro", REAL, "two"), store.find("bro"));
            assertEquals(LoginStore.ALL, store.rights("bro"));
            store.rights("bro", LoginStore.OPERATOR);
            store.save(new LoginStore.Entry("Bro", REAL, "three"), 3);
            assertEquals(LoginStore.OPERATOR, store.rights("bro"), "another password proves nothing");
            db.update("INSERT INTO players(uuid, name, updated_at) VALUES (?,?,?)", REAL.toString(), "Bro", 5);
            assertEquals(List.of(new Known(REAL, "Bro")), store.seen("BRO"));
            assertFalse(store.hasGroup(REAL));
        }
    }
}
