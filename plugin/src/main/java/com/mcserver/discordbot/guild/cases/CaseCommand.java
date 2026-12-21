package com.mcserver.discordbot.guild.cases;

import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.commands.CommandContext;
import com.mcserver.discordbot.commands.ReplyPolicy;
import com.mcserver.discordbot.commands.SlashCapable;
import com.mcserver.discordbot.guild.DiscordAudit;
import com.mcserver.discordbot.guild.GuildConfig;
import com.mcserver.discordbot.guild.GuildModules;
import com.mcserver.discordbot.guild.Interactions;
import com.mcserver.discordbot.guild.Staff;
import com.mcserver.discordbot.util.EmbedUtil;
import com.mcserver.discordbot.util.ModerationStore;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.interactions.commands.OptionMapping;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.build.CommandData;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import net.dv8tion.jda.api.interactions.commands.build.OptionData;
import net.dv8tion.jda.api.interactions.commands.build.SubcommandData;

import java.util.EnumSet;
import java.util.List;
import java.util.function.Supplier;

/**
 * Moderation cases. Every warn, kick, ban, mute and the like is already stored with a number; this module lets staff
 * look a case up, correct its reason (the old reason is kept as a note), add notes, list a member's cases and have
 * each new case posted to a mod-log channel. Everything here is private to staff.
 */
public class CaseCommand implements BotCommand, SlashCapable {

    public static final String MODULE = "cases";
    public static final String CHANNEL = "cases.channel-id";

    private final ModerationStore cases;
    private final CaseNotes notes;
    private final GuildConfig config;
    private final GuildModules modules;
    private final DiscordAudit audit;

    public CaseCommand(ModerationStore cases, CaseNotes notes, GuildConfig config, GuildModules modules, DiscordAudit audit) {
        this.cases = cases;
        this.notes = notes;
        this.config = config;
        this.modules = modules;
        this.audit = audit;
    }

    @Override public String getName() { return "case"; }
    @Override public String getDescription() { return "Look up and work on moderation cases"; }
    @Override public String getUsage() { return "/case <view|reason|note|list|channel>"; }
    @Override public String getExample() { return "/case note id:42 text:Talked to them in DMs"; }
    @Override public String getCategory() { return "Moderation"; }

    @Override
    public void execute(CommandContext event, String[] args) {
        event.replyPrivate("Please use the slash command: " + getUsage());
    }

    @Override
    public CommandData getSlashData() {
        OptionData id = new OptionData(OptionType.INTEGER, "id", "Case number", true).setMinValue(1);
        return Commands.slash("case", "Look up and work on moderation cases").addSubcommands(
                new SubcommandData("view", "Show a case and its notes").addOptions(id),
                new SubcommandData("reason", "Correct a case reason (the old one is kept as a note)").addOptions(id,
                        new OptionData(OptionType.STRING, "text", "New reason", true).setMaxLength(500)),
                new SubcommandData("note", "Add a staff note to a case").addOptions(id,
                        new OptionData(OptionType.STRING, "text", "The note", true).setMaxLength(CaseNotes.MAX_NOTE)),
                new SubcommandData("list", "List recent cases, of everyone or one member").addOptions(
                        new OptionData(OptionType.USER, "user", "Only this member", false)),
                new SubcommandData("channel", "Post every new case in a mod-log channel").addOptions(
                        new OptionData(OptionType.CHANNEL, "channel", "The channel (leave out to stop posting)", false)));
    }

    @Override
    public void executeSlash(SlashCommandInteractionEvent event) {
        Guild guild = event.getGuild();
        if (guild == null || !Staff.isModerator(event.getMember(), config)) {
            Interactions.reply(event, "You need to be staff (Moderate Members, Kick Members or a staff role) to use this command.");
            return;
        }
        String sub = event.getSubcommandName() == null ? "list" : event.getSubcommandName();
        String actor = event.getUser().getId();
        if (sub.equals("list")) {
            User user = event.getOption("user", OptionMapping::getAsUser);
            List<ModerationStore.Case> list = cases.recentCases(guild.getId(), user == null ? null : user.getId(), 15);
            StringBuilder sb = new StringBuilder();
            for (ModerationStore.Case c : list) sb.append(line(c)).append('\n');
            show(event, EmbedUtil.base().setTitle(user == null ? "Recent cases" : "Cases of " + user.getName())
                    .setDescription(sb.isEmpty() ? "No cases." : sb.toString()));
            return;
        }
        if (sub.equals("channel")) {
            if (!Staff.isManager(event.getMember())) {
                Interactions.reply(event, "You need the Manage Server permission to change the mod-log channel.");
                return;
            }
            var ch = event.getOption("channel", OptionMapping::getAsChannel);
            if (ch != null && !(ch instanceof TextChannel t && t.canTalk())) {
                Interactions.reply(event, "Please pick a text channel I can post in.");
                return;
            }
            config.set(guild.getId(), CHANNEL, ch == null ? "" : ch.getId());
            audit.record(guild.getId(), actor, "cases.channel", ch == null ? "" : ch.getId(), "");
            Interactions.reply(event, ch == null ? "New cases are no longer posted." : "New cases will be posted in " + ch.getAsMention() + ".");
            return;
        }
        long id = event.getOption("id", 0L, OptionMapping::getAsLong);
        ModerationStore.Case c = cases.getCase(guild.getId(), id);
        if (c == null) {
            Interactions.reply(event, "There is no case #" + id + " in this server.");
            return;
        }
        String text = event.getOption("text", "", OptionMapping::getAsString).trim();
        switch (sub) {
            case "reason" -> {
                if (text.isEmpty()) {
                    Interactions.reply(event, "Please give the new reason.");
                    return;
                }
                notes.add(guild.getId(), id, actor, "Reason changed from: " + c.reason());
                cases.updateReason(guild.getId(), id, text);
                audit.record(guild.getId(), actor, "case.reason", "#" + id, text);
                Interactions.reply(event, "Case #" + id + " reason updated.");
            }
            case "note" -> {
                if (text.isEmpty()) {
                    Interactions.reply(event, "Please write the note.");
                    return;
                }
                notes.add(guild.getId(), id, actor, text);
                audit.record(guild.getId(), actor, "case.note", "#" + id, "");
                Interactions.reply(event, "Note added to case #" + id + ".");
            }
            default -> {
                EmbedBuilder e = describe(c);
                StringBuilder sb = new StringBuilder();
                for (CaseNotes.Note n : notes.of(guild.getId(), id)) {
                    sb.append("<t:").append(n.createdAt()).append(":d> <@").append(n.authorId()).append(">: ").append(n.note()).append('\n');
                }
                if (!sb.isEmpty()) e.addField("Notes", sb.length() > 1024 ? sb.substring(0, 1020) + "..." : sb.toString(), false);
                show(event, e);
            }
        }
    }

    private void show(SlashCommandInteractionEvent event, EmbedBuilder embed) {
        event.replyEmbeds(embed.build()).setAllowedMentions(EnumSet.noneOf(Message.MentionType.class))
                .setEphemeral(ReplyPolicy.isPrivate(ReplyPolicy.Surface.PERSONAL_RESULT)).queue();
    }

    static String line(ModerationStore.Case c) {
        String reason = c.reason().length() > 60 ? c.reason().substring(0, 57) + "..." : c.reason();
        return "`#" + c.id() + "` **" + c.type() + "** <@" + c.userId() + "> by " + c.moderator() + ": " + reason
                + (c.revoked() ? " *(cleared)*" : "");
    }

    static EmbedBuilder describe(ModerationStore.Case c) {
        return EmbedUtil.base().setTitle("Case #" + c.id() + ": " + c.type())
                .addField("Member", "<@" + c.userId() + "> (" + c.userId() + ")", false)
                .addField("Moderator", c.moderator(), true)
                .addField("When", c.createdAt().length() >= 10 ? c.createdAt().substring(0, 10) : c.createdAt(), true)
                .addField("Reason", c.reason().isEmpty() ? "none" : c.reason(), false)
                .setFooter(c.revoked() ? "Cleared" : null);
    }

    /** Posts a new case to the server's mod-log channel, if the module is on there and a channel is set. */
    public void post(Supplier<JDA> jda, ModerationStore.Case c) {
        JDA current = jda.get();
        if (current == null || !modules.isOn(c.guildId(), MODULE)) return;
        Guild guild = current.getGuildById(c.guildId());
        if (guild == null) return;
        TextChannel channel = guild.getTextChannelById(config.id(c.guildId(), CHANNEL));
        if (channel == null || !channel.canTalk()) return;
        channel.sendMessageEmbeds(describe(c).build()).setAllowedMentions(EnumSet.noneOf(Message.MentionType.class))
                .queue(ok -> { }, err -> { });
    }
}
