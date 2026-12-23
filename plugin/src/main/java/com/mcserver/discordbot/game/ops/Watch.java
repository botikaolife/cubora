package com.mcserver.discordbot.game.ops;

/**
 * Decides when something that is measured again and again deserves an alert: only after it was bad for a while, once,
 * and not again before the quiet time is over. Pure; times are in seconds.
 */
final class Watch {

    enum Change { NONE, RAISED, RECOVERED }

    private long badSince = -1;
    private long goodSince = -1;
    private long raisedAt = Long.MIN_VALUE / 2;
    private boolean raised;

    /** @param hold how long it must be bad, and then good again, before that counts */
    Change see(boolean bad, long now, long hold, long quiet) {
        if (bad) {
            goodSince = -1;
            if (badSince < 0) badSince = now;
            if (raised || now - badSince < hold || now - raisedAt < quiet) return Change.NONE;
            raised = true;
            raisedAt = now;
            return Change.RAISED;
        }
        badSince = -1;
        if (!raised) return Change.NONE;
        if (goodSince < 0) goodSince = now;
        if (now - goodSince < hold) return Change.NONE;
        raised = false;
        return Change.RECOVERED;
    }
}
