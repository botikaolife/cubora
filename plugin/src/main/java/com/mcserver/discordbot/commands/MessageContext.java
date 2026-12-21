package com.mcserver.discordbot.commands;

import java.util.EnumSet;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.Role;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.entities.channel.unions.MessageChannelUnion;
import net.dv8tion.jda.api.events.message.MessageReceivedEvent;

import java.util.List;

/** {@link CommandContext} for a {@code !prefix} command: a thin wrapper over the message event. */
public final class MessageContext implements CommandContext {

    private final MessageReceivedEvent event;

    public MessageContext(MessageReceivedEvent event) {
        this.event = event;
    }

    @Override public MessageChannelUnion getChannel() { return event.getChannel(); }
    @Override public Member getMember() { return event.getMember(); }
    @Override public Guild getGuild() { return event.getGuild(); }
    @Override public User getAuthor() { return event.getAuthor(); }
    @Override public JDA getJDA() { return event.getJDA(); }

    @Override
    public List<Member> getMentionedMembers() {
        return event.getMessage().getMentions().getMembers();
    }

    @Override
    public List<User> getMentionedUsers() {
        return event.getMessage().getMentions().getUsers();
    }

    @Override
    public List<Role> getMentionedRoles() {
        return event.getMessage().getMentions().getRoles();
    }

    @Override
    public List<TextChannel> getMentionedTextChannels() {
        return event.getMessage().getMentions().getChannels(TextChannel.class);
    }

    @Override
    public void deleteInvocation() {
        event.getMessage().delete().queue(unused -> { }, error -> { });
    }

    @Override
    public void replyPrivate(String message) {
        // Usage and status texts echo roles, members and admin-written templates: show them, ping nobody.
        event.getChannel().sendMessage(message)
                .setAllowedMentions(EnumSet.noneOf(Message.MentionType.class)).queue();
    }

    @Override
    public boolean isSlash() {
        return false;
    }
}
