package com.mcserver.discordbot.util;

import com.mcserver.discordbot.commands.CommandContext;
import com.mcserver.discordbot.modcmd.ModFailure;
import com.mcserver.discordbot.modcmd.ModHierarchy;
import com.mcserver.discordbot.modcmd.ModReason;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.exceptions.ErrorResponseException;
import net.dv8tion.jda.api.requests.ErrorResponse;

import java.util.function.Consumer;

/**
 * Shared safety checks for moderation commands. Every command that acts on a member (kick/ban/mute/softban/
 * massban/nick/role/unmute/clearwarns) goes through {@link #canModerate} before doing anything. The decision
 * itself is the pure {@link ModHierarchy}; this class only reads the JDA facts for it.
 */
public class ModerationUtil {

    /** The reason why author may not act on target, or null when allowed. */
    public static ModHierarchy.Denial denial(Member author, Member target, Guild guild, JDA jda) {
        return ModHierarchy.check(
                target.getId().equals(author.getId()),
                target.getId().equals(jda.getSelfUser().getId()),
                author.hasPermission(Permission.ADMINISTRATOR),
                author.canInteract(target),
                guild.getSelfMember().canInteract(target));
    }

    /**
     * Returns true if author is allowed to act on target. If not, tells only the invoker why and returns
     * false - callers should just return immediately when this returns false.
     */
    public static boolean canModerate(CommandContext event, Member author, Member target) {
        ModHierarchy.Denial denial = denial(author, target, event.getGuild(), event.getJDA());
        if (denial == null) return true;
        event.replyPrivate(denial.message());
        return false;
    }

    /**
     * Finds a member by id. A member who is not in the cache is fetched, because "not cached" must never
     * be read as "not a member": that let a numeric id skip the role check. {@code found} gets null only
     * when Discord says the user is not in this server; any other failure goes to {@code failed}.
     */
    public static void resolveMember(Guild guild, String id, Consumer<Member> found, Consumer<Throwable> failed) {
        Member cached = guild.getMemberById(id);
        if (cached != null) {
            found.accept(cached);
            return;
        }
        guild.retrieveMemberById(id).queue(found, error -> {
            if (error instanceof ErrorResponseException e && e.getErrorResponse() == ErrorResponse.UNKNOWN_MEMBER) {
                found.accept(null);
            } else {
                failed.accept(error);
            }
        });
    }

    /** The cleaned reason, or null after telling the invoker it is too long. */
    public static String reasonOrRefuse(CommandContext event, String[] args, int from, int max) {
        ModReason.Result r = ModReason.clean(ArgsUtil.joinFrom(args, from), max);
        if (!r.ok()) {
            event.replyPrivate(r.error());
            return null;
        }
        return r.text();
    }

    /** Standard failure handler for JDA RestActions: a plain sentence, shown to the invoker only. */
    public static void reportFailure(CommandContext event, Throwable error) {
        event.replyPrivate(ModFailure.describe(errorCode(error), error.getMessage()));
    }

    /** Discord's error code, read through wrapped exceptions; 0 when there is none. */
    public static int errorCode(Throwable error) {
        Throwable t = error;
        for (int depth = 0; t != null && depth < 6; depth++, t = t.getCause()) {
            if (t instanceof ErrorResponseException e) return e.getErrorCode();
        }
        return 0;
    }

    /** True when @everyone is already denied "send messages" in the channel. */
    public static boolean everyoneDenied(TextChannel channel) {
        var override = channel.getPermissionOverride(channel.getGuild().getPublicRole());
        return override != null && override.getDenied().contains(Permission.MESSAGE_SEND);
    }

    /** Truncates text to fit an embed field (Discord's hard limit is 1024 chars per field value). */
    public static String truncate(String text, int max) {
        if (text == null) return "";
        return text.length() <= max ? text : text.substring(0, max - 1) + "…";
    }
}
