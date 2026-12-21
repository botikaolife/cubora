package com.mcserver.discordbot.game.auction;

/** Pure auction-house rules. */
public final class AuctionRules {

    private AuctionRules() { }

    /** Lowest acceptable next bid: the starting price, or the current bid raised by {@code stepPercent} (at least 1 cent). */
    public static long minimumBid(long startCents, Long currentBid, long stepPercent) {
        if (currentBid == null) return startCents;
        long step = Math.max(1, currentBid * Math.max(0, stepPercent) / 100);
        return currentBid + step;
    }

    /** A bid close to the end pushes the end back, so nobody wins by bidding in the last second. */
    public static long extendedExpiry(long expiresAt, long now, long windowSeconds) {
        return expiresAt - now < windowSeconds ? now + windowSeconds : expiresAt;
    }

    /** What the seller receives after the sale tax (percent, rounded down in the server's favour). */
    public static long sellerGets(long priceCents, long taxPercent) {
        long p = Math.max(0, Math.min(100, taxPercent));
        return priceCents - priceCents * p / 100;
    }
}
