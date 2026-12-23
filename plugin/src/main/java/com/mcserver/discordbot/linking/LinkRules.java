package com.mcserver.discordbot.linking;

import java.util.List;
import java.util.UUID;

/** Pure rules for account linking. */
public final class LinkRules {

    private LinkRules() { }

    /**
     * Seconds until {@code uuid} and {@code discordId} may be linked, judged by one account's history (newest first).
     * Linking the same pair again is always allowed. Moving to a different account needs {@code cooldown} seconds
     * since the last link, unless staff removed that link. This stops one Minecraft account from being passed around
     * to collect roles or money.
     */
    public static long relinkWait(List<LinkStore.HistoryRow> newestFirst, UUID uuid, String discordId, long now, long cooldown) {
        if (cooldown <= 0) return 0;
        for (LinkStore.HistoryRow row : newestFirst) {
            if (row.action().equals("STAFF_UNLINK")) return 0;
            if (!row.action().equals("LINK")) continue;
            if (row.uuid().equals(uuid) && row.discordId().equals(discordId)) return 0;
            return Math.max(0, row.at() + cooldown - now);
        }
        return 0;
    }

    /** "3h", "12m" or "less than a minute". */
    public static String waitText(long seconds) {
        if (seconds < 60) return "less than a minute";
        if (seconds < 3600) return (seconds + 59) / 60 + " minutes";
        return (seconds + 3599) / 3600 + " hours";
    }
}
