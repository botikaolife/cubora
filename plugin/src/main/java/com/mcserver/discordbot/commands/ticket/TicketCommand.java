package com.mcserver.discordbot.commands.ticket;

import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.commands.CommandContext;
import com.mcserver.discordbot.commands.ReplyPolicy;
import com.mcserver.discordbot.commands.SlashCapable;
import com.mcserver.discordbot.guild.tickets.TicketDesk;
import com.mcserver.discordbot.guild.tickets.TicketForm;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.build.CommandData;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import net.dv8tion.jda.api.interactions.commands.build.OptionData;
import net.dv8tion.jda.api.interactions.commands.build.SubcommandData;

import java.util.List;
import java.util.function.Consumer;

/**
 * Support tickets for members: {@code /ticket open [reason]} and {@code /ticket close}. The work is done by the
 * shared {@link TicketDesk}, so a ticket opened here behaves exactly like one opened from a panel: the owner is kept
 * in the channel topic (it survives a restart), the open and per-member limits are checked before any channel exists,
 * and with the tickets module on it gets claim and close buttons, a transcript and a rating request.
 */
public class TicketCommand implements BotCommand, SlashCapable {

    private final TicketDesk desk;

    public TicketCommand(TicketDesk desk) {
        this.desk = desk;
    }

    @Override public String getName() { return "ticket"; }
    @Override public String getDescription() { return "Open or close a private support ticket channel"; }
    @Override public String getUsage() { return "!ticket <open|close> [reason]"; }
    @Override public String getExample() { return "!ticket open Can't claim my land plot"; }
    @Override public String getCategory() { return "Utility"; }

    @Override
    public void execute(CommandContext event, String[] args) {
        if (args.length == 0) {
            event.replyPrivate("Usage: `" + getUsage() + "`");
            return;
        }

        Consumer<String> reply = msg -> event.getChannel().sendMessage(msg).queue();

        if (args[0].equalsIgnoreCase("open")) {
            String reason = args.length > 1 ? String.join(" ", List.of(args).subList(1, args.length)) : null;
            desk.open(event.getGuild(), event.getMember(), TicketForm.DEFAULT_TOPIC, reason, reply);
        } else if (args[0].equalsIgnoreCase("close")) {
            if (!(event.getChannel() instanceof TextChannel channel)) {
                reply.accept("This can only be run inside a ticket channel.");
                return;
            }
            desk.close(channel, event.getMember(), reply);
        } else {
            event.replyPrivate("Usage: `" + getUsage() + "`");
        }
    }

    @Override
    public CommandData getSlashData() {
        return Commands.slash(getName(), getDescription())
                .addSubcommands(
                        new SubcommandData("open", "Open a new support ticket")
                                .addOptions(new OptionData(OptionType.STRING, "reason", "What you need help with", false)),
                        new SubcommandData("close", "Close the ticket channel you're currently in")
                );
    }

    @Override
    public void executeSlash(SlashCommandInteractionEvent event) {
        String sub = event.getSubcommandName();
        if ("open".equals(sub)) {
            String reason = event.getOption("reason") != null ? event.getOption("reason").getAsString() : null;
            var form = reason == null ? desk.quickForm(event.getGuild()) : null;
            if (form != null) {
                event.replyModal(form).queue();
                return;
            }
            event.deferReply(ReplyPolicy.isPrivate(ReplyPolicy.Surface.TICKET_OPEN)).queue();
            desk.open(event.getGuild(), event.getMember(), TicketForm.DEFAULT_TOPIC, reason, msg -> event.getHook().sendMessage(msg).queue());
        } else if ("close".equals(sub)) {
            if (!(event.getChannel() instanceof TextChannel channel)) {
                event.reply("This can only be run inside a ticket channel.").setEphemeral(ReplyPolicy.isPrivate(ReplyPolicy.Surface.ERROR)).queue();
                return;
            }
            event.deferReply(ReplyPolicy.isPrivate(ReplyPolicy.Surface.TICKET_CLOSE)).queue();
            desk.close(channel, event.getMember(), msg -> event.getHook().sendMessage(msg).queue());
        }
    }
}
