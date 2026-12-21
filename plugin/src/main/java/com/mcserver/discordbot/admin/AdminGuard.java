package com.mcserver.discordbot.admin;

import com.mcserver.discordbot.bridge.BridgeFormat;
import com.mcserver.discordbot.commands.CommandContext;
import com.mcserver.discordbot.linking.LinkStore;
import com.mcserver.discordbot.util.EmbedUtil;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.Role;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/** Permission checks and audit trail shared by every server-admin command. */
public final class AdminGuard {

    private static final int MAX_DETAIL = 400;

    private final JavaPlugin plugin;
    private final AdminPermissions permissions;
    private final LinkStore linkStore;
    private final AdminAuditStore auditStore;
    private final Function<String, String> logChannel;

    public AdminGuard(JavaPlugin plugin, AdminPermissions permissions, LinkStore linkStore,
                      AdminAuditStore auditStore, Function<String, String> logChannel) {
        this.plugin = plugin;
        this.permissions = permissions;
        this.linkStore = linkStore;
        this.auditStore = auditStore;
        this.logChannel = logChannel;
    }

    public Tier tierOf(CommandContext event) {
        return tierOf(event.getMember(), event.getAuthor().getId());
    }

    /** The tier of someone who pressed a button or acted outside a command. {@code member} may be null (not in the server). */
    public Tier tierOf(Member member, String userId) {
        List<String> roleIds = new ArrayList<>();
        if (member != null) {
            for (Role role : member.getRoles()) roleIds.add(role.getId());
        }
        boolean discordAdmin = member != null && member.hasPermission(Permission.ADMINISTRATOR);
        return permissions.resolve(userId, roleIds, discordAdmin);
    }

    /** True if the invoker has at least {@code minimum}; otherwise tells them (privately where possible) and returns false. */
    public boolean require(CommandContext event, Tier minimum) {
        if (tierOf(event).atLeast(minimum)) return true;
        event.replyPrivate("You need the **" + minimum.label() + "** server tier for that. "
                + "Ask the server owner to add your role to `server-admin` in config.yml.");
        return false;
    }

    /** Plugin log + database + log channel (if one is set). Never throws. */
    public void audit(CommandContext event, Tier tier, String action, String detail) {
        audit(event.getAuthor(), event.getGuild(), tier, action, detail);
    }

    /** {@link #audit(CommandContext, Tier, String, String)} for buttons and native slash commands. */
    public void audit(User user, Guild guild, Tier tier, String action, String detail) {
        try {
            String safeDetail = clean(detail);
            String minecraftName = linkStore.getMinecraftNameByDiscordId(user.getId());

            plugin.getLogger().info("[Audit] " + user.getName() + (minecraftName != null ? " (" + minecraftName + ")" : "")
                    + " [" + tier.label() + "] " + action + (safeDetail.isEmpty() ? "" : ": " + safeDetail));

            String guildId = guild == null ? "" : guild.getId();
            auditStore.recordAsync(guildId, user.getId(), user.getName(), minecraftName, tier, action, safeDetail);

            if (guild == null) return;
            String channelId = logChannel.apply(guildId);
            if (channelId == null || channelId.isBlank()) return;
            TextChannel channel = guild.getTextChannelById(channelId);
            if (channel == null || !channel.canTalk()) return;

            EmbedBuilder embed = EmbedUtil.base()
                    .setTitle("🛡️ Server action")
                    .addField("Action", "`" + action + "`", true)
                    .addField("Tier", tier.label(), true)
                    .addField("Who", user.getAsMention() + " (" + BridgeFormat.escapeMarkdown(user.getName()) + ")"
                            + (minecraftName != null ? "\nMinecraft: **" + BridgeFormat.escapeMarkdown(minecraftName) + "**" : ""), false);
            if (!safeDetail.isEmpty()) embed.addField("Details", BridgeFormat.escapeMarkdown(safeDetail), false);
            channel.sendMessageEmbeds(embed.build())
                    .setAllowedMentions(List.<Message.MentionType>of())
                    .queue(ok -> { }, err -> { });
        } catch (RuntimeException e) {
            plugin.getLogger().warning("Could not write the audit entry: " + e);
        }
    }

    private static String clean(String detail) {
        if (detail == null) return "";
        String flat = detail.replaceAll("\\p{Cntrl}", " ").trim();
        return flat.length() > MAX_DETAIL ? flat.substring(0, MAX_DETAIL) + "…" : flat;
    }
}
