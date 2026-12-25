package com.mcserver.discordbot.game.worlds;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FrontDoorTest {

    @Test
    void theDoorOpensAMomentAfterTheLastWork() {
        FrontDoor.Wait w = new FrontDoor.Wait();
        w.start(1000, false);
        assertFalse(w.over(1000 + FrontDoor.Wait.START - 1));
        w.work(4000); // the launcher makes a world
        assertFalse(w.over(4000 + FrontDoor.Wait.AFTER_WORK - 1));
        assertTrue(w.over(4000 + FrontDoor.Wait.AFTER_WORK));
    }

    @Test
    void theFirstStartWaitsLongerForTheLauncher() {
        FrontDoor.Wait w = new FrontDoor.Wait();
        w.start(0, true);
        assertFalse(w.over(FrontDoor.Wait.START));
        assertTrue(w.over(FrontDoor.Wait.FIRST_START));
    }

    @Test
    void workThatNeverEndsDoesNotLockTheDoorForGood() {
        FrontDoor.Wait w = new FrontDoor.Wait();
        w.work(0);
        long later = FrontDoor.Wait.LONGEST;
        w.work(later);
        assertTrue(w.over(later));
    }

    @Test
    void onlyConsoleLinesThatChangeSomethingKeepItShut() {
        assertTrue(FrontDoor.setsUp("worlds create skyblock"));
        assertTrue(FrontDoor.setsUp("settings set worlds.enabled on"));
        assertFalse(FrontDoor.setsUp("worlds json"));
        assertFalse(FrontDoor.setsUp("settings list"));
        assertFalse(FrontDoor.setsUp("settings discord json"));
        assertFalse(FrontDoor.setsUp("say hello"));
        assertFalse(FrontDoor.setsUp(""));
    }
}
