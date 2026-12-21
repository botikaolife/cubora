package com.mcserver.discordbot.commands.ticket;

import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.commands.ReplyPolicy;
import com.mcserver.discordbot.commands.SlashCapable;
import com.mcserver.discordbot.support.SupportService;
import com.mcserver.discordbot.support.TicketRules;
import com.mcserver.discordbot.util.EmbedUtil;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.Role;
import net.dv8tion.jda.api.entities.channel.concrete.Category;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import com.mcserver.discordbot.commands.CommandContext;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.build.CommandData;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import net.dv8tion.jda.api.interactions.commands.build.OptionData;
import net.dv8tion.jda.api.interactions.commands.build.SubcommandData;
import net.dv8tion.jda.api.requests.restaction.ChannelAction;

import java.util.EnumSet;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Support tickets: `!ticket open [reason]` creates a private text channel
 * visible only to the requester, staff (the configured role, if any), and
 * anyone with server Administrator (which always sees everything - Discord
 * permission overrides can't hide a channel from Administrator).
 *
 * Ownership is stored in the channel topic ("ticket-owner:<id>") instead of
 * in-memory, so `!ticket close` still knows who can close it even after a
 * bot restart - same reasoning as everywhere else in this bot that avoids
 * silent in-memory state where a simple persisted marker will do.
 */
public class TicketCommand implements BotCommand, SlashCapable {

    /** guildId -> category / staff role ID (blank when not configured). */
    private final Function<String, String> ticketCategoryId;
    private final Function<String, String> staffRoleId;
    private final SupportService support;

    public TicketCommand(Function<String, String> ticketCategoryId, Function<String, String> staffRoleId, SupportService support) {
        this.ticketCategoryId = ticketCategoryId;
        this.staffRoleId = staffRoleId;
        this.support = support;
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
            openTicket(event.getGuild(), event.getMember(), reason, reply);
        } else if (args[0].equalsIgnoreCase("close")) {
            if (!(event.getChannel() instanceof TextChannel channel)) {
                reply.accept("This can only be run inside a ticket channel.");
                return;
            }
            closeTicket(channel, event.getMember(), reply);
        } else {
            reply.accept("Usage: `" + getUsage() + "`");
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
            event.deferReply(ReplyPolicy.isPrivate(ReplyPolicy.Surface.TICKET_OPEN)).queue();
            openTicket(event.getGuild(), event.getMember(), reason, msg -> event.getHook().sendMessage(msg).queue());
        } else if ("close".equals(sub)) {
            if (!(event.getChannel() instanceof TextChannel channel)) {
                event.reply("This can only be run inside a ticket channel.").setEphemeral(ReplyPolicy.isPrivate(ReplyPolicy.Surface.ERROR)).queue();
                return;
            }
            event.deferReply(ReplyPolicy.isPrivate(ReplyPolicy.Surface.TICKET_CLOSE)).queue();
            closeTicket(channel, event.getMember(), msg -> event.getHook().sendMessage(msg).queue());
        }
    }

    private void openTicket(Guild guild, Member author, String rawReason, Consumer<String> reply) {
        SupportService.Verdict reasonVerdict = support.ticketReason(rawReason);
        if (!reasonVerdict.ok()) {
            reply.accept(reasonVerdict.error());
            return;
        }
        String reason = reasonVerdict.text();

        String categoryId = ticketCategoryId.apply(guild.getId());
        Category category = (categoryId != null && !categoryId.isBlank()) ? guild.getCategoryById(categoryId) : null;

        // Tickets are counted by the owner in the channel topic, never by channel name.
        String authorId = author.getId();
        int openByMember = (int) guild.getTextChannels().stream()
                .filter(c -> TicketRules.ownerOf(c.getTopic()).filter(authorId::equals).isPresent())
                .count();
        String refusal = support.refuseTicket(guild.getId(), openByMember,
                category != null ? category.getChannels().size() : 0, category != null);
        if (refusal != null) {
            reply.accept(refusal);
            return;
        }

        String channelName = TicketRules.channelName(author.getUser().getName(), authorId);

        ChannelAction<TextChannel> action = guild.createTextChannel(channelName)
                .setTopic(TicketRules.topicFor(authorId))
                .addMemberPermissionOverride(author.getIdLong(),
                        EnumSet.of(Permission.VIEW_CHANNEL, Permission.MESSAGE_SEND, Permission.MESSAGE_HISTORY), EnumSet.noneOf(Permission.class))
                .addRolePermissionOverride(guild.getPublicRole().getIdLong(),
                        EnumSet.noneOf(Permission.class), EnumSet.of(Permission.VIEW_CHANNEL));

        String staffId = staffRoleId.apply(guild.getId());
        Role staffRole = (staffId != null && !staffId.isBlank()) ? guild.getRoleById(staffId) : null;
        if (staffRole != null) {
            action = action.addRolePermissionOverride(staffRole.getIdLong(),
                    EnumSet.of(Permission.VIEW_CHANNEL, Permission.MESSAGE_SEND, Permission.MESSAGE_HISTORY), EnumSet.noneOf(Permission.class));
        }

        if (category != null) {
            action = action.setParent(category);
        }

        action.queue(channel -> {
            EmbedBuilder embed = EmbedUtil.base()
                    .setTitle("🎫 New Ticket")
                    .addField("Opened by", author.getAsMention(), true)
                    .addField("Reason", reason, false)
                    .setDescription(staffRole != null
                            ? staffRole.getAsMention() + " a staff member will be with you shortly."
                            : "A staff member will be with you shortly.")
                    .setFooter("Run !ticket close (or /ticket close) in this channel when you're done.");
            channel.sendMessage(author.getAsMention() + (staffRole != null ? " " + staffRole.getAsMention() : ""))
                    .addEmbeds(embed.build()).queue();
            reply.accept("Opened your ticket: " + channel.getAsMention());
        }, error -> reply.accept("Couldn't create the ticket channel: " + error.getMessage()
                + " (the bot needs `Manage Channels`)."));
    }

    private void closeTicket(TextChannel channel, Member requester, Consumer<String> reply) {
        java.util.Optional<String> owner = TicketRules.ownerOf(channel.getTopic());
        if (owner.isEmpty()) {
            reply.accept("This isn't a ticket channel.");
            return;
        }

        boolean isOwner = requester.getId().equals(owner.get());
        String staffId = staffRoleId.apply(channel.getGuild().getId());
        boolean isStaff = staffId != null && !staffId.isBlank() && requester.getRoles().stream().anyMatch(r -> r.getId().equals(staffId));

        if (!TicketRules.canClose(isOwner, isStaff, requester.hasPermission(Permission.ADMINISTRATOR))) {
            reply.accept("Only the ticket opener or staff can close this.");
            return;
        }

        reply.accept("Closing this ticket in " + TicketRules.CLOSE_DELAY_SECONDS + " seconds...");
        channel.delete().reason("Ticket closed by " + requester.getUser().getName()).queueAfter(TicketRules.CLOSE_DELAY_SECONDS, TimeUnit.SECONDS);
    }
}
