package com.mcserver.discordbot.bridge;

import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.Webhook;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/**
 * Posts Minecraft chat under the player's own name and head, through one webhook the bot makes in the bridge channel
 * and finds again after a restart. When Discord does not allow that, the caller's plain way is used instead, so a
 * chat line is never lost to it.
 */
final class PlayerWebhook {

    private static final String NAME = "Cubora chat";
    /** After a failure the plain way is used for this long, then the webhook is tried again. */
    private static final long PAUSE_MILLIS = 10 * 60_000L;

    private String channelId;
    private CompletableFuture<Webhook> hook;
    private long pausedUntil;

    /**
     * @param plain   posts the same line the plain way
     * @param problem gets the reason when the webhook could not be used
     */
    void send(TextChannel channel, String name, String avatarUrl, String text, Runnable sent, Runnable plain, Consumer<String> problem) {
        CompletableFuture<Webhook> ready = usable(name) ? hook(channel) : null;
        if (ready == null) {
            plain.run();
            return;
        }
        ready.whenComplete((webhook, missing) -> {
            if (missing != null) {
                fail(ready, missing, plain, problem);
                return;
            }
            try {
                webhook.sendMessage(text).setUsername(name).setAvatarUrl(avatarUrl)
                        .setAllowedMentions(List.<Message.MentionType>of())
                        .queue(ok -> sent.run(), error -> fail(ready, error, plain, problem));
            } catch (RuntimeException e) {
                fail(ready, e, plain, problem);
            }
        });
    }

    private void fail(CompletableFuture<Webhook> used, Throwable error, Runnable plain, Consumer<String> problem) {
        boolean first;
        synchronized (this) {
            first = hook == used;
            if (first) {
                hook = null;
                pausedUntil = System.currentTimeMillis() + PAUSE_MILLIS;
            }
        }
        plain.run();
        if (first) problem.accept("could not post chat with player heads, so plain messages are used for now: " + error.getMessage());
    }

    /** The webhook of this channel, found or made once; null when it may not be used now. */
    private synchronized CompletableFuture<Webhook> hook(TextChannel channel) {
        if (!channel.getId().equals(channelId)) {
            channelId = channel.getId();
            hook = null;
            pausedUntil = 0;
        }
        if (hook != null) return hook;
        if (System.currentTimeMillis() < pausedUntil || !channel.getGuild().getSelfMember().hasPermission(channel, Permission.MANAGE_WEBHOOKS)) return null;
        String self = channel.getJDA().getSelfUser().getId();
        hook = channel.retrieveWebhooks().submit().thenCompose(all -> {
            for (Webhook found : all) {
                // Only a webhook this bot made shows its token.
                if (found.getToken() != null && found.getOwnerAsUser() != null && found.getOwnerAsUser().getId().equals(self)) {
                    return CompletableFuture.completedFuture(found);
                }
            }
            return channel.createWebhook(NAME).submit();
        });
        return hook;
    }

    /** Discord refuses a webhook name with these words in it. */
    static boolean usable(String name) {
        String lower = name.toLowerCase(java.util.Locale.ROOT);
        return !name.isBlank() && name.length() <= 80 && !lower.contains("discord") && !lower.contains("clyde");
    }
}
