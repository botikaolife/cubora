package com.mcserver.discordbot.linking;

import com.mcserver.discordbot.util.EmbedUtil;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.entities.MessageEmbed;

import java.util.UUID;
import java.util.function.Supplier;

/**
 * Everything that follows a successful link or unlink, whichever side it was started from:
 * the nickname, the Linked role and the "you are linked" message with a skin render.
 */
public class LinkEffects {

    private final Supplier<JDA> jda;
    private final LinkStore linkStore;
    private final LinkedRoleService linkedRole;
    private final boolean skinRender;
    private volatile java.util.function.Consumer<String> onChange = discordId -> { };

    /** Called with the Discord id after every link and unlink, on whichever thread did it (rank sync listens). */
    public void onChange(java.util.function.Consumer<String> listener) {
        this.onChange = listener;
    }

    public LinkEffects(Supplier<JDA> jda, LinkStore linkStore, LinkedRoleService linkedRole, boolean skinRender) {
        this.jda = jda;
        this.linkStore = linkStore;
        this.linkedRole = linkedRole;
        this.skinRender = skinRender;
    }

    /** The "Account Linked" embed, with the player's skin when {@code linked.skin-render} is on. */
    public MessageEmbed linkedEmbed(UUID uuid, String minecraftName) {
        EmbedBuilder embed = EmbedUtil.base()
                .setTitle("✅ Account Linked")
                .setDescription("Your Discord account is now connected to **" + minecraftName + "**.");
        if (skinRender) {
            embed.setImage(SkinRender.body(uuid, minecraftName))
                    .setThumbnail(SkinRender.avatar(uuid, minecraftName, 64))
                    .setFooter("Discord doesn't let bots change another account's avatar, so here's your skin instead.");
        }
        return embed.build();
    }

    /** Nickname + Linked role in every shared server. No message is sent. */
    public void applyLink(String discordId, String minecraftName) {
        for (String old : linkStore.drainDisplaced()) {
            if (old.equals(discordId)) continue;
            linkedRole.revoke(old);
            dm(old, "Your link to a Minecraft account was replaced: someone with access to that Minecraft account linked it to"
                    + " another Discord account. If that wasn't you, change your Minecraft password and tell the server's staff.");
            onChange.accept(old);
        }
        NicknameSync.syncAll(jda.get(), discordId, minecraftName);
        linkedRole.grant(discordId);
        onChange.accept(discordId);
    }

    /** {@link #applyLink} plus a DM with the skin render - for links finished in Minecraft, where Discord has no channel to answer in. */
    public void notifyLinked(String discordId, UUID uuid, String minecraftName) {
        applyLink(discordId, minecraftName);
        JDA api = jda.get();
        if (api == null) return;
        MessageEmbed embed = linkedEmbed(uuid, minecraftName);
        api.retrieveUserById(discordId).queue(
                user -> user.openPrivateChannel().queue(
                        dm -> dm.sendMessageEmbeds(embed).queue(ok -> { }, errSend -> { }),
                        errOpen -> { }),
                errUser -> { });
    }

    /** Removes the Linked role after an unlink. */
    public void applyUnlink(String discordId) {
        linkedRole.revoke(discordId);
        onChange.accept(discordId);
    }

    /** Best effort: people can have DMs closed. */
    public void dm(String discordId, String text) {
        JDA api = jda.get();
        if (api == null) return;
        api.retrieveUserById(discordId).queue(
                user -> user.openPrivateChannel().queue(dm -> dm.sendMessage(text).queue(ok -> { }, errSend -> { }), errOpen -> { }),
                errUser -> { });
    }
}
