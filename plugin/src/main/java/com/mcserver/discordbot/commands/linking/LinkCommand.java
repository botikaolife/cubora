package com.mcserver.discordbot.commands.linking;

import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.commands.CommandContext;
import com.mcserver.discordbot.linking.LinkStore;

import java.util.UUID;

/**
 * Starts linking from the Discord side: hands out a one-time code to enter in-game with
 * {@code /link <code>}. With a prefix command the code is sent by DM, because a
 * code posted in a channel could be redeemed by anyone watching it.
 */
public class LinkCommand implements BotCommand {

    private static final String DM_FAILED = "I couldn't DM you. Allow DMs from this server, or use the `/link` slash command instead.";

    private final LinkStore linkStore;

    public LinkCommand(LinkStore linkStore) {
        this.linkStore = linkStore;
    }

    @Override public String getName() { return "link"; }
    @Override public String getDescription() { return "Get a code to link your Minecraft account from Discord"; }
    @Override public String getUsage() { return "!link"; }
    @Override public String getExample() { return "!link"; }
    @Override public String getCategory() { return "Utility"; }

    @Override
    public void execute(CommandContext event, String[] args) {
        String discordId = event.getAuthor().getId();
        UUID existing = linkStore.getUuidByDiscordId(discordId);
        if (existing != null) {
            String name = linkStore.getUsername(existing);
            event.replyPrivate("You're already linked to **" + (name != null ? name : existing.toString())
                    + "**. Use `unlink` first if you want to change it.");
            return;
        }

        if (!linkStore.policy().open()) {
            event.replyPrivate("Account linking is turned off.");
            return;
        }
        if (!linkStore.mayIssueCode(discordId)) {
            event.replyPrivate("You asked for too many codes. Wait ten minutes and try again.");
            return;
        }
        String code = linkStore.createDiscordCode(discordId);
        String message = "Your link code is **" + code + "**. In Minecraft, run `/link " + code
                + "` within " + linkStore.policy().codeSeconds() / 60 + " minutes.";

        if (event.isSlash()) {
            event.replyPrivate(message);
            return;
        }
        event.getAuthor().openPrivateChannel().queue(
                dm -> dm.sendMessage(message).queue(
                        sent -> event.replyPrivate("📬 Check your DMs for the link code."),
                        errSend -> event.replyPrivate(DM_FAILED)),
                errOpen -> event.replyPrivate(DM_FAILED));
    }
}
