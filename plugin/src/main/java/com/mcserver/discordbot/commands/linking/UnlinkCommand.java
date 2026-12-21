package com.mcserver.discordbot.commands.linking;

import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.commands.CommandContext;
import com.mcserver.discordbot.linking.LinkEffects;
import com.mcserver.discordbot.linking.LinkStore;

import java.util.UUID;

/**
 * Self-service unlink — a player removes their own Discord<->Minecraft link.
 * Deliberately self-only (no target argument): this isn't a moderation
 * command, just account management, so there's no permission check beyond
 * "you can only unlink yourself".
 */
public class UnlinkCommand implements BotCommand {

    private final LinkStore linkStore;
    private final LinkEffects effects;

    public UnlinkCommand(LinkStore linkStore, LinkEffects effects) {
        this.linkStore = linkStore;
        this.effects = effects;
    }

    @Override public String getName() { return "unlink"; }
    @Override public String getDescription() { return "Unlink your Discord account from your Minecraft account"; }
    @Override public String getUsage() { return "!unlink"; }
    @Override public String getExample() { return "!unlink"; }
    @Override public String getCategory() { return "Utility"; }

    @Override
    public void execute(CommandContext event, String[] args) {
        String discordId = event.getAuthor().getId();
        UUID uuid = linkStore.getUuidByDiscordId(discordId);

        if (uuid == null) {
            event.replyPrivate("Your Discord account isn't linked to a Minecraft account.");
            return;
        }

        linkStore.unlink(uuid);
        effects.applyUnlink(discordId);
        event.replyPrivate("Unlinked. Run `/link` in Minecraft if you want to link again later.");
    }
}
