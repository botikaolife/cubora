package com.mcserver.discordbot.game.progress;

import java.util.List;

/** The built-in achievements. Each unlocks once, when a progression counter reaches its threshold. Pure. */
public final class Achievements {

    public record Achievement(String id, String name, String counter, long threshold, long rewardCents, String description) { }

    public static final List<Achievement> ALL = List.of(
            new Achievement("first_daily", "Good habit", Counters.DAILY_CLAIMS, 1, 5_000, "Claim your first daily reward."),
            new Achievement("week_streak", "Every day", Counters.DAILY_STREAK, 7, 25_000, "Reach a 7-day daily streak."),
            new Achievement("month_streak", "Devoted", Counters.DAILY_STREAK, 30, 100_000, "Reach a 30-day daily streak."),
            new Achievement("quester", "Quester", Counters.QUESTS, 10, 20_000, "Complete 10 daily quests."),
            new Achievement("quest_master", "Quest master", Counters.QUESTS, 100, 150_000, "Complete 100 daily quests."),
            new Achievement("worker", "Hard worker", Counters.JOB_LEVEL, 10, 30_000, "Reach level 10 in a job."),
            new Achievement("expert", "Expert", Counters.JOB_LEVEL, 25, 100_000, "Reach level 25 in a job."),
            new Achievement("bounty_hunter", "Bounty hunter", Counters.BOUNTIES, 1, 10_000, "Claim a bounty."),
            new Achievement("merchant", "Merchant", Counters.AUCTION_SALES, 10, 30_000, "Sell 10 items on the auction house."),
            new Achievement("lucky", "Lucky", Counters.CRATES, 10, 20_000, "Open 10 crates."),
            new Achievement("season_tier", "Climber", Counters.SEASON_TIERS, 5, 25_000, "Claim 5 season reward tiers."),
            new Achievement("first_win", "Winner", Counters.MATCHES_WON, 1, 5_000, "Win a match in an arena."),
            new Achievement("champion", "Champion", Counters.MATCHES_WON, 50, 100_000, "Win 50 matches in arenas."),
            new Achievement("event_star", "Event star", Counters.EVENTS_PLACED, 5, 50_000, "Come in the top three of 5 server events."));

    private Achievements() { }

    public static Achievement find(String id) {
        for (Achievement a : ALL) if (a.id().equalsIgnoreCase(id)) return a;
        return null;
    }

    /** Achievements of {@code counter} that {@code value} reaches. */
    public static List<Achievement> reached(String counter, long value) {
        return ALL.stream().filter(a -> a.counter().equals(counter) && value >= a.threshold()).toList();
    }

    /** Reward after the owner's multiplier (percent, 0 = no money). */
    public static long reward(Achievement a, long percent) {
        return Math.max(0, a.rewardCents()) * Math.max(0, Math.min(1000, percent)) / 100;
    }
}
