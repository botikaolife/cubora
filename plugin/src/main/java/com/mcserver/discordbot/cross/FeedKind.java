package com.mcserver.discordbot.cross;

/** What {@code /mcfeeds} can post. Staff kinds are refused in channels everyone can read. */
public enum FeedKind {
    PUNISHMENTS("bans, kicks, mutes and warnings", true),
    REPORTS("player reports", true),
    APPEALS("appeals", true),
    STAFF_ACTIONS("staff actions (the Minecraft audit log)", true),
    WHITELIST("whitelist requests", true),
    ACHIEVEMENTS("achievements", false),
    AUCTIONS("new auctions", false),
    BOUNTIES("new bounties", false),
    MATCHES("arena match results", false);

    private final String label;
    private final boolean staff;

    FeedKind(String label, boolean staff) {
        this.label = label;
        this.staff = staff;
    }

    public String label() {
        return label;
    }

    public boolean staff() {
        return staff;
    }
}
