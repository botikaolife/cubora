package com.mcserver.discordbot.cross;

/** Pure privacy rules for player cards. */
public final class CardRules {

    private CardRules() { }

    /**
     * Whether someone else may open a card. Looking a member up by their Discord account also needs that member to
     * show their Minecraft name in this server ({@code /profile}); looking up a Minecraft name does not reveal a link.
     */
    public static boolean mayView(AccountStore.Privacy privacy, boolean byMinecraftName, boolean minecraftShownHere) {
        return privacy.card() && (byMinecraftName || minecraftShownHere);
    }
}
