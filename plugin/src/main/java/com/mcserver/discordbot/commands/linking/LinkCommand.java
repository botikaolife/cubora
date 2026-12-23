package com.mcserver.discordbot.commands.linking;

import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.commands.CommandContext;
import com.mcserver.discordbot.commands.SlashCapable;
import com.mcserver.discordbot.commands.SlashContext;
import com.mcserver.discordbot.commands.ReplyPolicy;
import com.mcserver.discordbot.linking.LinkEffects;
import com.mcserver.discordbot.linking.LinkStore;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.interactions.commands.OptionMapping;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.build.CommandData;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import net.dv8tion.jda.api.interactions.commands.build.OptionData;

import java.util.UUID;

/**
 * The one Discord command for a member's own link. Without options it hands out a one-time code to enter in-game with
 * {@code /link <code>}; {@code action} unlinks, or (when the accounts module runs) shows the link, its history and
 * what others may see. With a prefix command the code is sent by DM, because a code posted in a channel could be
 * redeemed by anyone watching it.
 */
public class LinkCommand implements BotCommand, SlashCapable {

    /** Shows and changes what {@code /link action:status} and {@code action:history} are about. */
    public interface Account {
        void show(SlashCommandInteractionEvent event, boolean history);
    }

    private static final String DM_FAILED = "I couldn't DM you. Allow DMs from this server, or use the `/link` slash command instead.";

    private final LinkStore linkStore;
    private final LinkEffects effects;
    private Account account;

    public LinkCommand(LinkStore linkStore, LinkEffects effects) {
        this.linkStore = linkStore;
        this.effects = effects;
    }

    /** Set when the cross-platform modules start; without them only linking and unlinking work. */
    public void setAccount(Account account) {
        this.account = account;
    }

    @Override public String getName() { return "link"; }
    @Override public String getDescription() { return "Link your Minecraft account, see the link or remove it"; }
    @Override public String getUsage() { return "!link [unlink]"; }
    @Override public String getExample() { return "!link"; }
    @Override public String getCategory() { return "Utility"; }

    @Override
    public CommandData getSlashData() {
        return Commands.slash("link", "Link your Minecraft account, see the link or remove it").addOptions(
                new OptionData(OptionType.STRING, "action", "Leave empty to get a link code", false)
                        .addChoice("get a link code", "code")
                        .addChoice("show my link and privacy", "status")
                        .addChoice("show my link history", "history")
                        .addChoice("unlink my account", "unlink"),
                new OptionData(OptionType.BOOLEAN, "card", "Others may open your player card", false),
                new OptionData(OptionType.BOOLEAN, "discord", "Your card shows your Discord account", false),
                new OptionData(OptionType.BOOLEAN, "balance", "Others may see your balance", false));
    }

    @Override
    public void executeSlash(SlashCommandInteractionEvent event) {
        String action = event.getOption("action", OptionMapping::getAsString);
        // Choosing a privacy switch is asking to change it, not to get a code.
        if (action == null) {
            boolean privacy = event.getOption("card") != null || event.getOption("discord") != null || event.getOption("balance") != null;
            action = privacy ? "status" : "code";
        }
        if (account != null && (action.equals("status") || action.equals("history"))) {
            account.show(event, action.equals("history"));
            return;
        }
        event.deferReply(ReplyPolicy.isPrivate(ReplyPolicy.Surface.COMMAND_PLACEHOLDER)).queue();
        SlashContext context = SlashContext.of(event);
        switch (action) {
            case "unlink" -> unlink(context);
            case "status", "history" -> context.replyPrivate("That is not available on this server right now.");
            default -> code(context);
        }
        context.finish();
    }

    @Override
    public void execute(CommandContext event, String[] args) {
        if (args.length > 0 && args[0].equalsIgnoreCase("unlink")) unlink(event);
        else code(event);
    }

    /** Self-only on purpose: there is no target, so nobody can unlink someone else with it. */
    private void unlink(CommandContext event) {
        String discordId = event.getAuthor().getId();
        UUID uuid = linkStore.getUuidByDiscordId(discordId);
        if (uuid == null) {
            event.replyPrivate("Your Discord account isn't linked to a Minecraft account.");
            return;
        }
        linkStore.unlink(uuid);
        effects.applyUnlink(discordId);
        event.replyPrivate("Unlinked. Run `/link` if you want to link again later.");
    }

    private void code(CommandContext event) {
        String discordId = event.getAuthor().getId();
        UUID existing = linkStore.getUuidByDiscordId(discordId);
        if (existing != null) {
            String name = linkStore.getUsername(existing);
            event.replyPrivate("You're already linked to **" + (name != null ? name : existing.toString())
                    + "**. To change it, unlink first with `/link action:unlink`.");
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
