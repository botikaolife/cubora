package com.mcserver.discordbot.support;

import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Pure rules for support tickets. A ticket is a private channel; its owner is kept in the channel
 * topic so it survives a restart. Counting a member's open tickets is done by owner id, never by
 * channel name (two members can share a sanitized name, and a member can rename themselves).
 */
public final class TicketRules {

    public static final String TOPIC_PREFIX = "ticket-owner:";
    public static final int DEFAULT_PER_MEMBER = 1;
    public static final int MAX_PER_MEMBER = 5;
    /** Discord allows 50 channels in one category. */
    public static final int CATEGORY_LIMIT = 50;
    public static final int CLOSE_DELAY_SECONDS = 5;

    private static final Pattern OWNER = Pattern.compile("\\d{15,20}");
    private static final int NAME_PART_MAX = 20;

    private TicketRules() { }

    /**
     * {@code ticket-<name>-<last 4 digits of the id>}: lower case letters, digits and dashes only,
     * so two members with the same name get different channels, and a name with no usable
     * characters (all emoji, say) still gets one ({@code ticket-<last 6 digits>}).
     */
    public static String channelName(String userName, String userId) {
        String digits = userId == null ? "" : userId.replaceAll("\\D", "");
        String name = userName == null ? "" : userName.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-").replaceAll("^-+|-+$", "");
        if (name.length() > NAME_PART_MAX) name = name.substring(0, NAME_PART_MAX).replaceAll("-+$", "");
        if (name.isEmpty()) return "ticket-" + tail(digits, 6);
        return "ticket-" + name + "-" + tail(digits, 4);
    }

    public static String topicFor(String ownerId) {
        if (ownerId == null || !OWNER.matcher(ownerId).matches()) {
            throw new IllegalArgumentException("not a Discord id: " + ownerId);
        }
        return TOPIC_PREFIX + ownerId;
    }

    /** The owner id in a ticket topic, or empty when the topic is not exactly a ticket marker. */
    public static Optional<String> ownerOf(String topic) {
        if (topic == null || !topic.startsWith(TOPIC_PREFIX)) return Optional.empty();
        String id = topic.substring(TOPIC_PREFIX.length());
        return OWNER.matcher(id).matches() ? Optional.of(id) : Optional.empty();
    }

    /** A configured limit kept in 1..5; a missing value gives 1. */
    public static int perMember(Integer configured) {
        if (configured == null) return DEFAULT_PER_MEMBER;
        return Math.max(1, Math.min(MAX_PER_MEMBER, configured));
    }

    /** The reason a ticket cannot be opened, or null when it can. */
    public static String refuseOpen(int openByMember, int limit, int channelsInCategory, boolean hasCategory) {
        int max = perMember(limit);
        if (openByMember >= max) {
            return max == 1
                    ? "You already have an open ticket. Close it before opening another."
                    : "You already have " + openByMember + " open tickets (the limit is " + max + "). Close one first.";
        }
        if (hasCategory && channelsInCategory >= CATEGORY_LIMIT) {
            return "The ticket category is full (" + CATEGORY_LIMIT + " channels). Ask a moderator to clear old tickets.";
        }
        return null;
    }

    /** Only the opener, ticket staff or an Administrator may close. */
    public static boolean canClose(boolean isOwner, boolean isStaff, boolean isAdministrator) {
        return isOwner || isStaff || isAdministrator;
    }

    private static String tail(String digits, int n) {
        if (digits.isEmpty()) return "0".repeat(n);
        return digits.length() <= n ? digits : digits.substring(digits.length() - n);
    }
}
