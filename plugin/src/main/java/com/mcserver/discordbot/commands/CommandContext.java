package com.mcserver.discordbot.commands;

import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.Role;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.entities.channel.unions.MessageChannelUnion;

import java.util.List;

/**
 * Exactly what the commands need from "the thing that invoked them" - a
 * {@code !prefix} message ({@link MessageContext}) or a {@code /slash}
 * interaction ({@link SlashContext}). Commands never see JDA's event types,
 * so one implementation serves both entry points.
 *
 * The parameter in command code is still called {@code event} so command
 * bodies barely changed when this was introduced.
 */
public interface CommandContext {

    MessageChannelUnion getChannel();

    /** The invoking member (null only for events that did not come from a guild). */
    Member getMember();

    Guild getGuild();

    User getAuthor();

    JDA getJDA();

    List<Member> getMentionedMembers();

    List<User> getMentionedUsers();

    List<Role> getMentionedRoles();

    List<TextChannel> getMentionedTextChannels();

    /**
     * Removes the invoking message so the command stays discreet. A no-op for
     * slash commands (there is no visible invocation to remove).
     */
    void deleteInvocation();

    /**
     * Replies so that, where the platform allows it, only the invoker sees it:
     * an ephemeral reply for slash commands. Prefix commands cannot whisper,
     * so the text is posted in the channel.
     */
    void replyPrivate(String message);

    boolean isSlash();
}
