package com.mcserver.discordbot.guild.starboard;

import java.util.List;

/** Pure starboard rules. */
public final class StarboardRules {

    public static final String CHANNEL = "starboard.channel-id";
    public static final String THRESHOLD = "starboard.threshold";
    public static final String EMOJI = "starboard.emoji";
    public static final String EXCLUDED = "starboard.excluded-channel-ids";
    public static final String DEFAULT_EMOJI = "⭐";

    private StarboardRules() { }

    /** True when a message in {@code channelId} may go to the starboard at all. */
    public static boolean eligibleChannel(String channelId, String starboardChannelId, List<String> excluded, boolean nsfw) {
        return !channelId.equals(starboardChannelId) && !excluded.contains(channelId) && !nsfw;
    }

    /** What to do with a message that now has {@code stars}: post it, update the existing post, or nothing. */
    public enum Action { POST, UPDATE, NONE }

    public static Action decide(int stars, int threshold, boolean alreadyPosted) {
        if (alreadyPosted) return Action.UPDATE;
        return stars >= threshold ? Action.POST : Action.NONE;
    }

    /** Stars that count: reactions minus the author's own and the bots'. Never below zero. */
    public static int countable(int reactions, boolean authorReacted, int botReactions) {
        return Math.max(0, reactions - (authorReacted ? 1 : 0) - botReactions);
    }
}
