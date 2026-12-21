package com.mcserver.discordbot.community;

import com.mcserver.discordbot.bridge.BridgeFormat;
import com.mcserver.discordbot.linking.LinkStore;
import com.mcserver.discordbot.linking.LinkedRoleService;
import com.mcserver.discordbot.util.EmbedUtil;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.Role;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.events.guild.member.GuildMemberJoinEvent;
import net.dv8tion.jda.api.events.guild.member.GuildMemberRemoveEvent;
import net.dv8tion.jda.api.events.guild.member.update.GuildMemberUpdatePendingEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Welcome and goodbye messages, the autorole and the Linked role for people who (re)join.
 *
 * Membership screening: when a server makes new members accept the rules first, they are "pending" and
 * cannot see channels yet. The autorole is held back until they pass screening, so it is not handed to
 * someone who never gets in.
 */
public class MemberListener extends ListenerAdapter {

    private static final String LINK_HINT = "\n\nLink your Minecraft account: run `/link` here and enter the code in Minecraft with `/link <code>`,"
            + " or run `/link` in Minecraft and send the code to me in a direct message.";

    private final CommunitySettings settings;
    private final LinkStore linkStore;
    private final LinkedRoleService linkedRole;
    private final Consumer<String> warn;

    public MemberListener(CommunitySettings settings, LinkStore linkStore, LinkedRoleService linkedRole, Consumer<String> warn) {
        this.settings = settings;
        this.linkStore = linkStore;
        this.linkedRole = linkedRole;
        this.warn = warn;
    }

    @Override
    public void onGuildMemberJoin(GuildMemberJoinEvent event) {
        Member member = event.getMember();
        Guild guild = event.getGuild();
        try {
            if (!member.isPending()) applyAutoRole(guild, member);
            if (linkStore.getMinecraftNameByDiscordId(member.getId()) != null) {
                linkedRole.grantIn(guild, member.getId());
            }
            sendMessage(guild, member.getUser(), member, CommunitySettings.WELCOME);
        } catch (RuntimeException e) {
            warn.accept("Welcome/autorole failed for " + member.getId() + " in " + guild.getName() + ": " + e.getMessage());
        }
    }

    @Override
    public void onGuildMemberUpdatePending(GuildMemberUpdatePendingEvent event) {
        if (event.getMember().isPending()) return;
        try {
            applyAutoRole(event.getGuild(), event.getMember());
        } catch (RuntimeException e) {
            warn.accept("Autorole failed for " + event.getMember().getId() + " in " + event.getGuild().getName() + ": " + e.getMessage());
        }
    }

    @Override
    public void onGuildMemberRemove(GuildMemberRemoveEvent event) {
        if (event.getUser().isBot()) return;
        try {
            sendMessage(event.getGuild(), event.getUser(), event.getMember(), CommunitySettings.GOODBYE);
        } catch (RuntimeException e) {
            warn.accept("Goodbye message failed in " + event.getGuild().getName() + ": " + e.getMessage());
        }
    }

    private void applyAutoRole(Guild guild, Member member) {
        String roleId = AutoRoleRules.pick(settings.autoRole(guild.getId()), member.getId(), member.getUser().isBot());
        if (roleId.isEmpty()) return;
        Role role = guild.getRoleById(roleId);
        if (role == null) {
            warn.accept("Autorole in " + guild.getName() + " points at a role that no longer exists. Fix it with /autorole.");
            return;
        }
        Member self = guild.getSelfMember();
        if (!self.hasPermission(Permission.MANAGE_ROLES) || !self.canInteract(role)) {
            warn.accept("Autorole in " + guild.getName() + ": I can't give " + role.getName()
                    + ". I need Manage Roles and my highest role must be above it.");
            return;
        }
        if (member.getRoles().contains(role)) return;
        guild.addRoleToMember(member, role).queue(ok -> { }, err -> warn.accept("Autorole failed: " + err.getMessage()));
    }

    private void sendMessage(Guild guild, User user, Member member, String kind) {
        CommunitySettings.Message cfg = settings.message(guild.getId(), kind);
        if (!cfg.usable()) return;
        TextChannel channel = guild.getTextChannelById(cfg.channelId());
        if (channel == null || !channel.canTalk()) {
            warn.accept("The " + kind + " message in " + guild.getName() + " was not sent: the channel is gone or "
                    + "I can't post there. Fix it with /" + kind + " channel.");
            return;
        }

        String text = render(guild, user, member, cfg.template());
        if (kind.equals(CommunitySettings.WELCOME) && cfg.linkHint()) text += LINK_HINT;
        text = CommunityRules.fit(text);

        // Only the joining member can be pinged: a template can never ping @everyone or a role.
        EnumSet<Message.MentionType> allowed = EnumSet.of(Message.MentionType.USER);
        if (cfg.embed()) {
            EmbedBuilder embed = EmbedUtil.base()
                    .setDescription(text.length() > 4000 ? text.substring(0, 4000) : text)
                    .setThumbnail(user.getEffectiveAvatarUrl());
            channel.sendMessageEmbeds(embed.build()).setAllowedMentions(allowed).queue(ok -> { }, err -> warn.accept(
                    "The " + kind + " message in " + guild.getName() + " failed: " + err.getMessage()));
        } else {
            channel.sendMessage(text).setAllowedMentions(allowed).queue(ok -> { }, err -> warn.accept(
                    "The " + kind + " message in " + guild.getName() + " failed: " + err.getMessage()));
        }
    }

    /** Public so {@code /welcome test} shows exactly what a real join would. */
    public String render(Guild guild, User user, Member member, String template) {
        Map<String, String> values = new HashMap<>();
        String display = member != null ? member.getEffectiveName() : user.getName();
        String minecraft = linkStore.getMinecraftNameByDiscordId(user.getId());
        values.put("mention", user.getAsMention());
        values.put("name", BridgeFormat.escapeMarkdown(display));
        values.put("username", BridgeFormat.escapeMarkdown(user.getName()));
        values.put("id", user.getId());
        values.put("server", BridgeFormat.escapeMarkdown(guild.getName()));
        values.put("count", String.valueOf(guild.getMemberCount()));
        values.put("minecraft", minecraft == null ? "not linked" : BridgeFormat.escapeMarkdown(minecraft));
        return Placeholders.render(template, values);
    }
}
