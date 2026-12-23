package com.mcserver.discordbot.game.arena;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.economy.EconomyStore;
import com.mcserver.discordbot.game.progress.DeliveryStore;
import com.mcserver.discordbot.game.progress.Progression;
import com.mcserver.discordbot.game.progress.RewardSpec;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PlayRewardsTest {

    @Test
    void aRewardIsPaidOnceAndKeptOnRecord() throws Exception {
        try (Database db = Database.openInMemory()) {
            EconomyStore eco = new EconomyStore(db);
            boolean[] money = {true};
            Progression progression = new Progression(null, db, null, eco, new DeliveryStore(db), () -> "$");
            PlayRewards rewards = new PlayRewards(db, progression, () -> "$", () -> money[0]);
            UUID ann = UUID.randomUUID();
            eco.ensureAccount(ann, 0);
            List<RewardSpec> prizes = List.of(RewardSpec.parse(new String[] {"MONEY", "50"}, 0, n -> true), RewardSpec.parse(new String[] {"KEY", "common", "2"}, 0, n -> true));
            assertEquals(2, rewards.pay(ann, prizes, "event:1", "place 1", "Won").size());
            assertTrue(rewards.pay(ann, prizes, "event:1", "place 1", "Won").isEmpty(), "asking again pays nothing");
            assertEquals(5000, eco.find(ann));
            assertEquals(2, progression.keys(ann, "common"));
            assertEquals(2, rewards.paid("event:1", 10).size());
            assertEquals(0, rewards.matchesPaidSince(ann, 0), "events do not use up the daily matches");

            money[0] = false;
            assertEquals(1, rewards.pay(ann, prizes, "match:9", "win", "Won").size(), "no money while the economy is off");
            assertEquals(5000, eco.find(ann));
            assertEquals(1, rewards.matchesPaidSince(ann, 0));
        }
    }
}
