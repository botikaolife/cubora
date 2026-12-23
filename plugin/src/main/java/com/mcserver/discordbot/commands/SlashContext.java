package com.mcserver.discordbot.commands;

import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.Role;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.entities.channel.ChannelType;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.entities.channel.unions.GuildChannelUnion;
import net.dv8tion.jda.api.entities.channel.unions.MessageChannelUnion;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.interactions.commands.OptionMapping;

import java.util.ArrayList;
import java.util.List;

/**
 * {@link CommandContext} for a {@code /slash} invocation of a prefix-style
 * command. The interaction is acknowledged with an ephemeral "thinking"
 * reply; the command then posts its output to the channel exactly like the
 * prefix version, and {@link #finish()} removes the placeholder (unless the
 * command used {@link #replyPrivate(String)}, in which case that text becomes
 * the ephemeral reply).
 *
 * The slash options declared in {@link SlashSpecs} are flattened into the
 * same {@code args[]} / mention lists a prefix message would produce, so the
 * command body cannot tell the difference.
 */
public final class SlashContext implements CommandContext {

    private final SlashCommandInteractionEvent event;
    private final List<String> args = new ArrayList<>();
    private final List<Member> members = new ArrayList<>();
    private final List<User> users = new ArrayList<>();
    private final List<Role> roles = new ArrayList<>();
    private final List<TextChannel> channels = new ArrayList<>();
    private boolean privateReplyUsed;
    /** Set once the command body has returned and the placeholder was removed; later private text is a follow-up. */
    private boolean finished;

    private SlashContext(SlashCommandInteractionEvent event) {
        this.event = event;
    }

    /** For a command that defines its own slash form and has already deferred the reply. */
    public static SlashContext of(SlashCommandInteractionEvent event) {
        return new SlashContext(event);
    }

    public static SlashContext from(SlashCommandInteractionEvent event, SlashSpecs.Spec spec) {
        SlashContext ctx = new SlashContext(event);
        for (SlashSpecs.Opt opt : spec.options()) {
            OptionMapping mapping = event.getOption(opt.name());
            if (mapping == null) continue;
            switch (opt.type()) {
                case USER -> {
                    User user = mapping.getAsUser();
                    ctx.args.add(user.getAsMention());
                    ctx.users.add(user);
                    Member member = mapping.getAsMember();
                    if (member != null) ctx.members.add(member);
                }
                case ROLE -> {
                    Role role = mapping.getAsRole();
                    ctx.args.add(role.getAsMention());
                    ctx.roles.add(role);
                }
                case CHANNEL -> {
                    GuildChannelUnion channel = mapping.getAsChannel();
                    ctx.args.add("<#" + channel.getId() + ">");
                    if (channel.getType() == ChannelType.TEXT) ctx.channels.add(channel.asTextChannel());
                }
                case INTEGER -> ctx.args.add(String.valueOf(mapping.getAsLong()));
                default -> {
                    for (String part : mapping.getAsString().trim().split("\\s+")) {
                        if (!part.isEmpty()) ctx.args.add(part);
                    }
                }
            }
        }
        return ctx;
    }

    /** The flattened argument list to hand to {@link BotCommand#execute}. */
    public String[] getArgs() {
        return args.toArray(new String[0]);
    }

    /** Call once the command has run: clears the "thinking" placeholder if nothing private was said. */
    public void finish() {
        finished = true;
        if (!privateReplyUsed) {
            event.getHook().deleteOriginal().queue(unused -> { }, error -> { });
        }
    }

    /** Reports an unexpected failure to the invoker only. */
    public void fail(String message) {
        replyPrivate(message);
    }

    @Override public MessageChannelUnion getChannel() { return event.getChannel(); }
    @Override public Member getMember() { return event.getMember(); }
    @Override public Guild getGuild() { return event.getGuild(); }
    @Override public User getAuthor() { return event.getUser(); }
    @Override public JDA getJDA() { return event.getJDA(); }
    @Override public List<Member> getMentionedMembers() { return members; }
    @Override public List<User> getMentionedUsers() { return users; }
    @Override public List<Role> getMentionedRoles() { return roles; }
    @Override public List<TextChannel> getMentionedTextChannels() { return channels; }

    @Override
    public void deleteInvocation() {
        // Nothing visible to delete: the placeholder reply is ephemeral and removed by finish().
    }

    @Override
    public void replyPrivate(String message) {
        // The first private text fills the placeholder. After finish() the placeholder is gone (an async failure
        // can arrive later), and a second private text has nothing to edit: both go out as ephemeral follow-ups.
        if (privateReplyUsed || finished) {
            privateReplyUsed = true;
            event.getHook().sendMessage(message).setEphemeral(ReplyPolicy.isPrivate(ReplyPolicy.Surface.ERROR)).queue();
        } else {
            privateReplyUsed = true;
            event.getHook().editOriginal(message).queue();
        }
    }

    @Override
    public boolean isSlash() {
        return true;
    }
}
