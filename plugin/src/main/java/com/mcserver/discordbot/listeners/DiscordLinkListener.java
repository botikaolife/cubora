package com.mcserver.discordbot.listeners;

import net.dv8tion.jda.api.events.message.MessageReceivedEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import com.mcserver.discordbot.linking.LinkStore;
import com.mcserver.discordbot.linking.LinkEffects;

import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Handles the DM side of /link account linking (§0.2 / §2 Phase 8).
 * A player runs /link in-game, gets a 6-digit code, and DMs it to
 * this bot. This listener is the only thing that reads DMs — everything else
 * (moderation, fun, utility commands) stays guild-only via MessageListener.
 *
 * Uses this plugin's own {@link LinkStore} (SQLite) as the single source
 * of truth for the uuid<->discord_id link.
 *
 * On a successful link this also:
 *  - Sets the member's server nickname to their Minecraft username in every
 *    mutual guild the bot can manage (skipped where the bot lacks
 *    MANAGE_NICKNAMES, or the target outranks/owns the guild - Discord
 *    itself rejects those and there's nothing to do about it).
 *  - Gives them the Linked role (if one is set up).
 *  - Shows a render of their current Minecraft skin.
 *
 * NOTE on "profile picture": there is no Discord bot API to set another
 * user's avatar (global or per-server) - only a user can change their own
 * avatar, and bots can only ever change *their own bot account's* avatar.
 * So instead of silently failing to do something impossible, the linked
 * confirmation embeds a full-body render of the player's live skin
 * (via mc-heads.net, keyed off their UUID) so the "cool photo" ask is met
 * as closely as the platform allows.
 */
public class DiscordLinkListener extends ListenerAdapter {

    private static final Pattern CODE_PATTERN = Pattern.compile("\\d{6}");

    private final LinkStore linkStore;
    private final LinkEffects effects;

    public DiscordLinkListener(LinkStore linkStore, LinkEffects effects) {
        this.linkStore = linkStore;
        this.effects = effects;
    }

    @Override
    public void onMessageReceived(MessageReceivedEvent event) {
        if (event.getAuthor().isBot() || event.isFromGuild()) return;

        String content = event.getMessage().getContentRaw().trim();

        if (!CODE_PATTERN.matcher(content).matches()) {
            event.getChannel().sendMessage(
                    "Send the 6-digit code from `/link` (run in-game) to link your Minecraft account."
            ).queue();
            return;
        }

        if (linkStore.isRateLimited(event.getAuthor().getId())) {
            event.getChannel().sendMessage("Too many invalid codes. Please wait a few minutes and try again.").queue();
            return;
        }

        LinkStore.Redeemed result = linkStore.redeemFromDiscord(content, event.getAuthor().getId());
        if (result.outcome() == LinkStore.Outcome.CLOSED) {
            event.getChannel().sendMessage("Account linking is turned off right now.").queue();
            return;
        }
        if (result.outcome() == LinkStore.Outcome.COOLDOWN) {
            event.getChannel().sendMessage("One of these accounts was linked to a different account recently. Try again in "
                    + com.mcserver.discordbot.linking.LinkRules.waitText(result.waitSeconds()) + ", or ask the server's staff.").queue();
            return;
        }
        UUID uuid = result.uuid();

        if (uuid == null) {
            event.getChannel().sendMessage(
                    "That code is invalid or has expired. Run `/link` in-game again to get a new one."
            ).queue();
            return;
        }

        String username = linkStore.getUsername(uuid);
        String displayName = (username != null) ? username : uuid.toString();

        // The embed carries the skin render (when linked.skin-render is on); nickname and Linked role follow.
        event.getChannel().sendMessageEmbeds(effects.linkedEmbed(uuid, displayName)).queue();
        effects.applyLink(event.getAuthor().getId(), displayName);
    }
}
