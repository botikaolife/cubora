package com.mcserver.discordbot.guild.suggest;

import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.commands.CommandContext;
import com.mcserver.discordbot.commands.SlashCapable;
import com.mcserver.discordbot.guild.DiscordAudit;
import com.mcserver.discordbot.guild.GuildConfig;
import com.mcserver.discordbot.guild.Interactions;
import com.mcserver.discordbot.guild.Staff;
import com.mcserver.discordbot.util.EmbedUtil;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.interactions.commands.OptionMapping;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.build.CommandData;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import net.dv8tion.jda.api.interactions.commands.build.OptionData;
import net.dv8tion.jda.api.interactions.commands.build.SubcommandData;

import java.awt.Color;

/**
 * Staff decisions on suggestions made with {@code /suggest}: approve, deny, consider or mark as implemented, with a
 * reason. The suggestion's message gets the status, and its author a direct message.
 */
public class SuggestionCommand implements BotCommand, SlashCapable {

    private final SuggestionStore store;
    private final GuildConfig config;
    private final DiscordAudit audit;

    public SuggestionCommand(SuggestionStore store, GuildConfig config, DiscordAudit audit) {
        this.store = store;
        this.config = config;
        this.audit = audit;
    }

    @Override public String getName() { return "suggestion"; }
    @Override public String getDescription() { return "Decide on suggestions: approve, deny, consider or mark implemented"; }
    @Override public String getUsage() { return "/suggestion <decide|list>"; }
    @Override public String getExample() { return "/suggestion decide id:12 status:approved reason:Coming next week"; }
    @Override public String getCategory() { return "Community"; }

    @Override
    public void execute(CommandContext event, String[] args) {
        event.replyPrivate("Please use the slash command: " + getUsage());
    }

    @Override
    public CommandData getSlashData() {
        OptionData status = new OptionData(OptionType.STRING, "status", "The decision", true);
        for (SuggestionStore.Status s : SuggestionStore.Status.values()) {
            if (s != SuggestionStore.Status.OPEN) status.addChoice(s.label(), s.name());
        }
        OptionData listStatus = new OptionData(OptionType.STRING, "status", "Which suggestions (default: open)", false);
        for (SuggestionStore.Status s : SuggestionStore.Status.values()) listStatus.addChoice(s.label(), s.name());
        return Commands.slash("suggestion", "Decide on suggestions: approve, deny, consider or mark implemented").addSubcommands(
                new SubcommandData("decide", "Give a suggestion a status").addOptions(
                        new OptionData(OptionType.INTEGER, "id", "Suggestion number", true).setMinValue(1), status,
                        new OptionData(OptionType.STRING, "reason", "Why (shown on the suggestion)", false).setMaxLength(500)),
                new SubcommandData("list", "List suggestions by status").addOptions(listStatus));
    }

    @Override
    public void executeSlash(SlashCommandInteractionEvent event) {
        Guild guild = event.getGuild();
        if (guild == null || !Staff.isStaff(event.getMember(), config)) {
            Interactions.reply(event, "Only staff can decide on suggestions.");
            return;
        }
        if ("list".equals(event.getSubcommandName())) {
            SuggestionStore.Status status = SuggestionStore.Status.parse(event.getOption("status", "OPEN", OptionMapping::getAsString));
            StringBuilder sb = new StringBuilder();
            for (SuggestionStore.Suggestion s : store.withStatus(guild.getId(), status, 15)) {
                String text = s.text().length() > 80 ? s.text().substring(0, 77) + "..." : s.text();
                sb.append("#").append(s.id()).append(" by <@").append(s.authorId()).append(">: ").append(text).append('\n');
            }
            Interactions.reply(event, sb.isEmpty() ? "No " + status.label().toLowerCase() + " suggestions." : sb.toString());
            return;
        }
        long id = event.getOption("id", 0L, OptionMapping::getAsLong);
        SuggestionStore.Suggestion s = store.find(guild.getId(), id);
        if (s == null) {
            Interactions.reply(event, "There is no suggestion #" + id + " here. New suggestions get a number in their footer.");
            return;
        }
        SuggestionStore.Status status = SuggestionStore.Status.parse(event.getOption("status", OptionMapping::getAsString));
        if (status == null || status == SuggestionStore.Status.OPEN) {
            Interactions.reply(event, "Please pick a decision.");
            return;
        }
        String reason = event.getOption("reason", "", OptionMapping::getAsString).trim();
        store.decide(s.id(), status, event.getUser().getId(), reason);
        audit.record(guild.getId(), event.getUser().getId(), "suggestion." + status.name().toLowerCase(), "#" + s.id(), reason);
        EmbedBuilder embed = EmbedUtil.base().setColor(color(status)).setTitle("💡 Suggestion #" + s.id() + ": " + status.label())
                .setDescription(s.text())
                .addField("Decision", status.label() + " by " + event.getUser().getAsMention() + (reason.isEmpty() ? "" : "\n" + reason), false)
                .setFooter("Suggestion #" + s.id());
        TextChannel channel = guild.getTextChannelById(s.channelId());
        if (channel != null) channel.editMessageEmbedsById(s.messageId(), embed.build()).queue(ok -> { }, err -> { });
        event.getJDA().retrieveUserById(s.authorId()).queue(user -> user.openPrivateChannel().queue(dm ->
                        dm.sendMessage("Your suggestion #" + s.id() + " in **" + guild.getName() + "** was marked **" + status.label() + "**"
                                + (reason.isEmpty() ? "." : ": " + reason)).queue(ok -> { }, err -> { }), err -> { }),
                err -> { });
        Interactions.reply(event, "Suggestion #" + s.id() + " is now " + status.label() + ".");
    }

    static Color color(SuggestionStore.Status status) {
        return switch (status) {
            case APPROVED, IMPLEMENTED -> new Color(0x2e, 0xcc, 0x71);
            case DENIED -> new Color(0xe7, 0x4c, 0x3c);
            case CONSIDERING -> new Color(0xf1, 0xc4, 0x0f);
            default -> EmbedUtil.BLUE;
        };
    }
}
