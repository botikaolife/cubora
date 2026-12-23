package com.mcserver.discordbot.cross;

import com.mcserver.discordbot.admin.Tier;
import com.mcserver.discordbot.game.mod.ModCommands;
import com.mcserver.discordbot.game.mod.ModService;
import com.mcserver.discordbot.game.mod.ModView;
import com.mcserver.discordbot.game.mod.Sanction;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.util.Tasks;
import com.mcserver.discordbot.util.ModerationStore;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.audit.ActionType;
import net.dv8tion.jda.api.audit.AuditLogEntry;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.UserSnowflake;
import net.dv8tion.jda.api.events.guild.GuildAuditLogEntryCreateEvent;
import net.dv8tion.jda.api.exceptions.ErrorResponseException;
import net.dv8tion.jda.api.exceptions.PermissionException;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import net.dv8tion.jda.api.requests.ErrorResponse;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * Copies bans and mutes between Minecraft and Discord for linked players. Four switches per server, all off until
 * staff turn them on. A copy is only made when the person who punished may do the same on the other side, and only a
 * copy the sync made is ever lifted by it. Everything runs on the community timer thread, in order.
 */
public final class ModSync extends ListenerAdapter {

    static final String BANS_TO_DISCORD = "modsync.bans-to-discord";
    static final String MUTES_TO_DISCORD = "modsync.mutes-to-discord";
    static final String BANS_TO_MINECRAFT = "modsync.bans-to-minecraft";
    static final String MUTES_TO_MINECRAFT = "modsync.mutes-to-minecraft";

    private final CrossContext ctx;
    private final MirrorStore mirrors;
    private final Cursors cursors;
    private final ModerationStore cases;

    public ModSync(CrossContext ctx, MirrorStore mirrors, Cursors cursors, ModerationStore cases) {
        this.ctx = ctx;
        this.mirrors = mirrors;
        this.cursors = cursors;
        this.cases = cases;
    }

    private boolean on(String guildId, String key) {
        return ctx.modules.isOn(guildId, CrossModules.MODSYNC) && ctx.config.flag(guildId, key, false);
    }

    // ---- Minecraft to Discord ----------------------------------------------------------------------------------------

    public void tick() {
        JDA jda = ctx.connected();
        if (jda == null) return;
        long now = CrossContext.now();
        for (String kind : new String[] {"BAN", "MUTE"}) {
            String name = "modsync." + kind;
            long cursor = cursors.get(name, "SELECT MAX(id) FROM " + (kind.equals("BAN") ? "mc_sanctions" : "mc_punishments"));
            for (MirrorStore.McCase c : mirrors.after(kind, cursor)) {
                // Moved on first: a copy that fails is reported, never repeated.
                cursors.set(name, c.id());
                if (c.createdAt() < now - Cursors.STALE_SECONDS || mirrors.cameFromDiscord(kind, c.id()) || !mirrors.active(kind, c.id(), now)) continue;
                String discordId = ctx.links.getDiscordId(c.target());
                if (discordId == null) continue;
                for (Guild guild : jda.getGuilds()) {
                    if (on(guild.getId(), kind.equals("BAN") ? BANS_TO_DISCORD : MUTES_TO_DISCORD)) toDiscord(guild, kind, c, discordId, now);
                }
            }
        }
        for (MirrorStore.Mirror m : mirrors.openOnDiscord()) {
            if (!mirrors.active(m.kind(), m.mcCase(), now)) liftOnDiscord(jda, m, now);
        }
    }

    private void toDiscord(Guild guild, String kind, MirrorStore.McCase c, String discordId, long now) {
        boolean ban = kind.equals("BAN");
        Permission needed = ban ? Permission.BAN_MEMBERS : Permission.MODERATE_MEMBERS;
        String ref = (ban ? "B" : "P") + c.id();
        Member self = guild.getSelfMember();
        CrossContext.Lookup target = CrossContext.member(guild, discordId);
        String problem = null;
        if (!target.known()) problem = "Discord couldn't be asked about the member";
        else if (target.member() == null && !ban) return; // nobody to time out
        else if (!self.hasPermission(needed)) problem = "the bot lacks " + needed.getName();
        else if (target.member() != null && !self.canInteract(target.member())) problem = "the member's role is above the bot's";
        else if (c.actor() != null) problem = actorProblem(guild, c.actor(), needed, target.member());
        if (problem != null) {
            ctx.auditSync(guild, "modsync.skipped", c.targetName(), ref + " not copied to Discord: " + problem);
            return;
        }
        // A punishment staff already gave on Discord stays theirs: copying over it would make the sync lift it later.
        if (ban ? banned(guild, discordId) : target.member().isTimedOut()) return;
        String reason = ModSyncRules.reason("Minecraft " + ref + " by " + c.actorName() + ": ", c.reason());
        try {
            if (ban) {
                guild.ban(UserSnowflake.fromId(discordId), 0, TimeUnit.SECONDS).reason(reason).complete();
            } else {
                long seconds = ModSyncRules.timeoutSeconds(c.expiresAt(), now);
                if (seconds <= 0) return;
                target.member().timeoutFor(Duration.ofSeconds(seconds)).reason(reason).complete();
            }
        } catch (RuntimeException e) {
            ctx.auditSync(guild, "modsync.skipped", c.targetName(), ref + " not copied to Discord: Discord refused it");
            return;
        }
        mirrors.add(true, kind, guild.getId(), discordId, c.target(), c.id(), now);
        cases.addEntry(guild.getId(), discordId, kind, reason, "Minecraft sync");
        ctx.auditSync(guild, ban ? "modsync.ban" : "modsync.mute", c.targetName(), "to Discord: " + reason);
    }

    /** True when Discord already has a ban. When Discord can't be asked, it counts as banned and nothing is copied. */
    private static boolean banned(Guild guild, String discordId) {
        try {
            guild.retrieveBan(UserSnowflake.fromId(discordId)).complete();
            return true;
        } catch (ErrorResponseException e) {
            return e.getErrorResponse() != ErrorResponse.UNKNOWN_BAN;
        } catch (RuntimeException e) {
            return true;
        }
    }

    /** The console may always; a player needs a linked account with the same permission and a higher role. */
    private String actorProblem(Guild guild, UUID actor, Permission needed, Member target) {
        String actorDiscord = ctx.links.getDiscordId(actor);
        if (actorDiscord == null) return "the staff member has no linked Discord account";
        Member member = CrossContext.member(guild, actorDiscord).member();
        if (member == null || !member.hasPermission(needed)) return "the staff member lacks " + needed.getName() + " on Discord";
        if (target != null && !member.canInteract(target)) return "the staff member's role is not above the member's";
        return null;
    }

    private void liftOnDiscord(JDA jda, MirrorStore.Mirror m, long now) {
        Guild guild = jda.getGuildById(m.guildId());
        if (guild == null) return;
        boolean ban = m.kind().equals("BAN");
        try {
            if (ban) {
                guild.unban(UserSnowflake.fromId(m.discordId())).reason("Minecraft case B" + m.mcCase() + " ended").complete();
            } else {
                CrossContext.Lookup target = CrossContext.member(guild, m.discordId());
                if (!target.known()) return;
                if (target.member() != null && target.member().isTimedOut()) {
                    target.member().removeTimeout().reason("Minecraft case P" + m.mcCase() + " ended").complete();
                }
            }
        } catch (ErrorResponseException | PermissionException e) {
            // Already lifted by hand, or the bot may not: either way there is nothing to try again.
            mirrors.lifted(m.id(), now);
            ctx.auditSync(guild, "modsync.lift-failed", m.discordId(), "Discord refused to lift the copied " + m.kind().toLowerCase(java.util.Locale.ROOT));
            return;
        } catch (RuntimeException e) {
            return; // connection trouble: next tick
        }
        mirrors.lifted(m.id(), now);
        cases.addEntry(guild.getId(), m.discordId(), ban ? "UNBAN" : "UNMUTE", "The Minecraft " + (ban ? "ban" : "mute") + " ended", "Minecraft sync");
        ctx.auditSync(guild, ban ? "modsync.unban" : "modsync.unmute", m.discordId(), "on Discord");
    }

    // ---- Discord to Minecraft ----------------------------------------------------------------------------------------

    /** A moderation command of this bot was used. Called on a Discord thread. */
    public void onAction(ModerationStore.Action a) {
        String kind = ModSyncRules.kindOf(a.type());
        if (kind == null || a.moderatorId() == null) return; // AutoMod stays on Discord
        ctx.tasks.later(0, () -> toMinecraft(a.guildId(), a.userId(), kind, a.reason(), a.moderatorId(), a.seconds()));
    }

    /** A ban or unban made in Discord itself or by another bot. This bot's own ones are handled where they are made. */
    @Override
    public void onGuildAuditLogEntryCreate(GuildAuditLogEntryCreateEvent event) {
        AuditLogEntry e = event.getEntry();
        if (e.getType() != ActionType.BAN && e.getType() != ActionType.UNBAN) return;
        Guild guild = event.getGuild();
        if (!ctx.modules.isOn(guild.getId(), CrossModules.MODSYNC)) return;
        if (e.getUserIdLong() == guild.getSelfMember().getIdLong()) return;
        String kind = e.getType() == ActionType.BAN ? "BAN" : "UNBAN";
        ctx.tasks.later(0, () -> toMinecraft(guild.getId(), e.getTargetId(), kind, e.getReason(), Long.toUnsignedString(e.getUserIdLong()), null));
    }

    private void toMinecraft(String guildId, String discordId, String kind, String rawReason, String moderatorId, Long seconds) {
        boolean ban = kind.endsWith("BAN");
        JDA jda = ctx.connected();
        Guild guild = jda == null ? null : jda.getGuildById(guildId);
        if (guild == null) return;
        long now = CrossContext.now();
        if (kind.startsWith("UN")) {
            // Lifting follows the copy, even if the switch was turned off since.
            if (ctx.modules.isOn(guildId, CrossModules.MODSYNC)) liftInMinecraft(guild, ban ? "BAN" : "MUTE", discordId, now);
            return;
        }
        if (!on(guildId, ban ? BANS_TO_MINECRAFT : MUTES_TO_MINECRAFT) || !ctx.running("moderation")) return;
        CrossContext.Person target = ctx.byDiscord(discordId);
        if (target == null) return;
        Member moderator = CrossContext.member(guild, moderatorId).member();
        CrossContext.Person by = moderator == null ? null : ctx.byDiscord(moderatorId);
        String problem = null;
        boolean exempt = false;
        if (!ctx.tier(moderator).atLeast(Tier.ADMIN)) problem = "the moderator lacks the admin tier for the Minecraft server";
        else if (by != null && by.uuid().equals(target.uuid())) problem = "it is the moderator's own account";
        else {
            exempt = ctx.bridge.callSyncBlocking(() -> {
                Player online = Bukkit.getPlayer(target.uuid());
                return online != null && online.hasPermission(ModCommands.EXEMPT_PERMISSION);
            });
            if (exempt) problem = "the player is exempt";
            else if (ban && ctx.game.sanctions().activeBan(target.uuid(), now) != null) return; // already banned there
        }
        if (problem != null) {
            ctx.auditSync(guild, "modsync.skipped", target.name(), "Discord " + kind.toLowerCase(java.util.Locale.ROOT) + " not copied to Minecraft: " + problem);
            return;
        }
        ModService.Who actor = ctx.actor(moderator.getUser());
        String reason = ModSyncRules.reason("Discord: ", rawReason);
        long caseId;
        if (ban) {
            caseId = ctx.game.sanctions().add(target.uuid(), target.name(), actor.uuid(), actor.name(), Sanction.BAN, reason, now, null);
            Sanction stored = new Sanction(caseId, target.uuid(), target.name(), actor.name(), Sanction.BAN, reason, now, null, null, null);
            Tasks.sync(ctx.plugin, () -> {
                Player online = Bukkit.getPlayer(target.uuid());
                if (online != null) online.kickPlayer(stored.joinMessage(now));
            });
        } else {
            ModService.Issue issue = ctx.game.mod().mute(ModService.Who.player(target.uuid(), target.name()), actor, false,
                    ModSyncRules.muteSeconds(seconds), reason);
            if (!issue.ok()) return;
            caseId = issue.punishment().id();
            Tasks.sync(ctx.plugin, () -> {
                Player online = Bukkit.getPlayer(target.uuid());
                if (online != null) Msg.err(online, ModView.muteNotice(issue.punishment(), now));
            });
        }
        mirrors.add(false, kind, guildId, discordId, target.uuid(), caseId, now);
        ctx.audit(guild, moderator.getUser(), ban ? "modsync.ban" : "modsync.mute", target.name(), "to Minecraft, case " + (ban ? "B" : "P") + caseId + ": " + reason);
    }

    private void liftInMinecraft(Guild guild, String kind, String discordId, long now) {
        for (MirrorStore.Mirror m : mirrors.openFor(kind, guild.getId(), discordId)) {
            mirrors.lifted(m.id(), now);
            if (m.fromMinecraft()) continue; // Minecraft punished first: its punishment stays, only the copy is gone
            boolean lifted = kind.equals("BAN") ? ctx.game.sanctions().revoke(m.mcCase(), now, "Discord sync")
                    : ctx.game.mod().revoke(m.mcCase(), "Discord sync").isPresent();
            if (lifted) ctx.auditSync(guild, kind.equals("BAN") ? "modsync.unban" : "modsync.unmute", m.discordId(), "in Minecraft, case " + (kind.equals("BAN") ? "B" : "P") + m.mcCase());
        }
    }
}
