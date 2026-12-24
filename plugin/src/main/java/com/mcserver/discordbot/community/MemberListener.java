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
import net.dv8tion.jda.api.utils.FileUpload;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import javax.imageio.ImageIO;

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
    private volatile File background;

    public MemberListener(CommunitySettings settings, LinkStore linkStore, LinkedRoleService linkedRole, Consumer<String> warn) {
        this.settings = settings;
        this.linkStore = linkStore;
        this.linkedRole = linkedRole;
        this.warn = warn;
    }

    /** The owner's own picture for the style {@code own}. */
    public void background(File file) {
        this.background = file;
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

        String message = text;
        if (kind.equals(CommunitySettings.WELCOME) && settings.picture(guild.getId()).enabled()
                && guild.getSelfMember().hasPermission(channel, Permission.MESSAGE_ATTACH_FILES, Permission.MESSAGE_EMBED_LINKS)) {
            // A picture that cannot be drawn or fetched never costs the member their welcome.
            picture(guild, user, member).whenComplete((png, problem) -> {
                if (problem != null) warn.accept("The welcome picture could not be drawn: " + problem.getMessage());
                post(guild, user, channel, kind, cfg, message, problem == null ? png : null);
            });
            return;
        }
        post(guild, user, channel, kind, cfg, message, null);
    }

    /** The picture a join of this person gives. */
    CompletableFuture<byte[]> picture(Guild guild, User user, Member member) {
        CommunitySettings.Picture style = settings.picture(guild.getId());
        String display = member != null ? member.getEffectiveName() : user.getName();
        // Emoji and other alphabets are not in the picture's font; the plain username always is.
        String name = PixelFont.drawable(display).length() < 2 ? user.getName() : display;
        String footer = guild.getName() + "  #" + guild.getMemberCount();
        return user.getEffectiveAvatar().download(256)
                .thenApply(in -> {
                    try (in) {
                        return ImageIO.read(in);
                    } catch (IOException e) {
                        return null;
                    }
                })
                .exceptionally(e -> null)
                .thenApplyAsync(avatar -> {
                    try {
                        return WelcomePicture.png(style.style(), style.title(), name, footer, avatar, background);
                    } catch (IOException e) {
                        throw new UncheckedIOException(e);
                    }
                });
    }

    private void post(Guild guild, User user, TextChannel channel, String kind, CommunitySettings.Message cfg, String text, byte[] png) {
        // Only the joining member can be pinged: a template can never ping @everyone or a role.
        EnumSet<Message.MentionType> allowed = EnumSet.of(Message.MentionType.USER);
        if (cfg.embed() || png != null) {
            EmbedBuilder embed = EmbedUtil.base()
                    .setDescription(text.length() > 4000 ? text.substring(0, 4000) : text)
                    .setThumbnail(png == null ? user.getEffectiveAvatarUrl() : null);
            if (png != null) embed.setImage("attachment://welcome.png");
            var action = channel.sendMessageEmbeds(embed.build());
            if (png != null) action = action.addFiles(FileUpload.fromData(png, "welcome.png"));
            // Someone who just joined is only notified by a mention outside the embed.
            if (cfg.template().contains("{mention}")) action = action.setContent(user.getAsMention());
            action.setAllowedMentions(allowed).queue(ok -> { }, err -> warn.accept(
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
