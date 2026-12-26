package com.mcserver.discordbot.automod;

import com.mcserver.discordbot.util.EmbedUtil;
import com.mcserver.discordbot.util.ModerationStore;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.Role;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.events.message.MessageReceivedEvent;
import net.dv8tion.jda.api.events.message.MessageUpdateEvent;

import java.time.OffsetDateTime;
import java.time.Duration;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Applies automod to guild messages. Not a JDA listener on its own: {@code MessageListener} calls
 * {@link #check} first and stops handling the message (chat bridge, XP, commands) when it returns true,
 * so a deleted invite link is never relayed into Minecraft.
 *
 * Staff (Administrator, Manage Server or Manage Messages), exempt roles and exempt channels are skipped.
 * Deleting happens for every offending message; warning, timing out and logging each happen at most once every
 * 30 seconds per person (logging per broken rule), so a spam burst produces one warning and one log entry, not fifty.
 */
public class AutoModListener {

    private static final long PUNISH_COOLDOWN_MILLIS = 30_000L;
    private static final String MODERATOR = "AutoMod";

    private final AutoModStore store;
    private final AutoModEngine engine;
    private final ModerationStore moderationStore;
    private final Function<String, String> fallbackLogChannel;
    private final Consumer<String> warn;
    private final PunishCooldown cooldown = new PunishCooldown(PUNISH_COOLDOWN_MILLIS);

    public AutoModListener(AutoModStore store, AutoModEngine engine, ModerationStore moderationStore,
                           Function<String, String> fallbackLogChannel, Consumer<String> warn) {
        this.store = store;
        this.engine = engine;
        this.moderationStore = moderationStore;
        this.fallbackLogChannel = fallbackLogChannel;
        this.warn = warn;
    }

    /** @return true if the message was removed (or is being removed) and nothing else should handle it */
    public boolean check(MessageReceivedEvent event) {
        if (!event.isFromGuild() || event.getAuthor().isBot() || event.isWebhookMessage()) return false;
        return apply(event.getMessage(), event.getMember(), false);
    }

    /** The same rules for a message whose text was just edited, except the ones about sending too often. */
    public void checkEdit(MessageUpdateEvent event) {
        if (!event.isFromGuild() || event.getAuthor().isBot() || event.getMessage().isWebhookMessage()) return;
        OffsetDateTime edited = event.getMessage().getTimeEdited();
        Long editedAt = edited == null ? null : edited.toInstant().toEpochMilli();
        if (!AutoModEngine.isFreshEdit(editedAt, System.currentTimeMillis())) return;
        apply(event.getMessage(), event.getMember(), true);
    }

    private boolean apply(Message message, Member member, boolean edit) {
        if (member == null) return false;
        Guild guild = message.getGuild();
        AutoModConfig config = store.get(guild.getId());
        if (!config.enabled()) return false;

        // hasPermission(a, b, c) needs ALL of them, so test each one: any single staff permission exempts.
        boolean staff = member.hasPermission(Permission.ADMINISTRATOR) || member.hasPermission(Permission.MANAGE_SERVER)
                || member.hasPermission(Permission.MESSAGE_MANAGE);
        Set<String> roleIds = member.getRoles().stream().map(Role::getId).collect(Collectors.toSet());
        if (AutoModEngine.isExempt(config, message.getChannel().getId(), roleIds, staff)) {
            // Staff who try it out would think AutoMod is broken, so they are told why nothing happened.
            if (staff && !AutoModEngine.isExempt(config, message.getChannel().getId(), roleIds, false)) tellStaff(config, message, member);
            return false;
        }

        int mentions = message.getMentions().getUsers().size() + message.getMentions().getRoles().size();
        AutoModEngine.Msg msg = new AutoModEngine.Msg(guild.getId(), member.getId(), message.getChannel().getId(),
                message.getContentRaw(), mentions);
        List<AutoModEngine.Violation> violations = edit
                ? engine.checkEdit(config, msg) : engine.check(config, msg, System.currentTimeMillis());
        if (violations.isEmpty()) return false;

        Set<Action> actions = EnumSet.noneOf(Action.class);
        for (AutoModEngine.Violation violation : violations) actions.addAll(config.rule(violation.rule()).actions());
        if (actions.isEmpty()) return false;

        String reason = violations.stream().map(AutoModEngine.Violation::reason).collect(Collectors.joining("; "));
        String rules = violations.stream().map(v -> v.rule().key()).collect(Collectors.joining(", "));

        boolean delete = actions.contains(Action.DELETE);
        if (delete) message.delete().queue(ok -> { }, err -> warn.accept("AutoMod could not delete a message in #"
                + message.getChannel().getName() + " (it needs Manage Messages there): " + err.getMessage()));

        String who = guild.getId() + ":" + member.getId();
        long now = System.currentTimeMillis();
        boolean warned = actions.contains(Action.WARN) && cooldown.ready(who + ":warn", now);
        boolean timedOut = actions.contains(Action.TIMEOUT) && cooldown.ready(who + ":timeout", now);
        if (warned) warnMember(message, member, reason, delete);
        if (timedOut) timeout(guild, member, config.timeoutMinutes(), reason);
        if (actions.contains(Action.LOG) && cooldown.ready(who + ":log:" + rules, now)) {
            log(guild, config, member, message, rules, reason, actions);
        }
        if (warned || timedOut) engine.reset(guild.getId(), member.getId());
        return delete;
    }

    private void tellStaff(AutoModConfig config, Message message, Member member) {
        AutoModEngine.Msg msg = new AutoModEngine.Msg(message.getGuild().getId(), member.getId(), message.getChannel().getId(),
                message.getContentRaw(), message.getMentions().getUsers().size() + message.getMentions().getRoles().size());
        if (engine.checkEdit(config, msg).isEmpty() || !cooldown.ready(msg.guildId() + ":" + member.getId() + ":staff", System.currentTimeMillis())) return;
        message.reply("AutoMod left this message alone because you are staff (server owner, Administrator, Manage Server or Manage Messages). "
                        + "To check staff too: `/automod action:staff name:on`")
                .setAllowedMentions(EnumSet.noneOf(Message.MentionType.class))
                .mentionRepliedUser(false)
                .queue(sent -> sent.delete().queueAfter(20, TimeUnit.SECONDS, ok -> { }, err -> { }), err -> { });
    }

    private void warnMember(Message message, Member member, String reason, boolean deleted) {
        try {
            moderationStore.addEntry(message.getGuild().getId(), member.getId(), "WARN", "AutoMod: " + reason, MODERATOR);
        } catch (RuntimeException e) {
            warn.accept("AutoMod could not save a warning: " + e.getMessage());
        }
        String notice = "⚠️ " + member.getAsMention() + ", AutoMod: " + reason + (deleted ? " (message removed)." : ".");
        message.getChannel().sendMessage(notice)
                .setAllowedMentions(EnumSet.of(Message.MentionType.USER))
                .queue(sent -> sent.delete().queueAfter(8, TimeUnit.SECONDS, ok -> { }, err -> { }), err -> { });
    }

    private void timeout(Guild guild, Member member, int minutes, String reason) {
        Member self = guild.getSelfMember();
        if (!self.hasPermission(Permission.MODERATE_MEMBERS) || !self.canInteract(member)) {
            warn.accept("AutoMod can't time out " + member.getId() + " in " + guild.getName()
                    + " (needs Moderate Members and a role above theirs).");
            return;
        }
        member.timeoutFor(Duration.ofMinutes(minutes)).reason("AutoMod: " + reason).queue(
                ok -> {
                    try {
                        moderationStore.addEntry(guild.getId(), member.getId(), "MUTE",
                                "AutoMod: " + reason + " (" + minutes + "m)", MODERATOR);
                    } catch (RuntimeException e) {
                        warn.accept("AutoMod could not save a timeout: " + e.getMessage());
                    }
                },
                err -> warn.accept("AutoMod timeout failed: " + err.getMessage()));
    }

    private void log(Guild guild, AutoModConfig config, Member member, Message message,
                     String rules, String reason, Set<Action> actions) {
        String content = message.getContentDisplay();
        String channelId = config.logChannelId().isBlank() ? fallbackLogChannel.apply(guild.getId()) : config.logChannelId();
        if (channelId == null || channelId.isBlank()) return;
        TextChannel channel = guild.getTextChannelById(channelId);
        if (channel == null || !channel.canTalk()) return;

        String shown = content.length() > 900 ? content.substring(0, 899) + "…" : content;
        EmbedBuilder embed = EmbedUtil.base()
                .setTitle("🛡️ AutoMod")
                .addField("User", member.getAsMention() + " (" + member.getId() + ")", true)
                .addField("Channel", message.getChannel().getAsMention(), true)
                .addField("Rule", rules, true)
                .addField("Reason", reason, false)
                .addField("Actions", Action.format(actions), true)
                .addField("Message", shown.isBlank() ? "(no text)" : "```" + shown.replace("```", "'''") + "```", false);
        channel.sendMessageEmbeds(embed.build()).setAllowedMentions(EnumSet.noneOf(Message.MentionType.class)).queue(ok -> { }, err -> { });
    }
}
