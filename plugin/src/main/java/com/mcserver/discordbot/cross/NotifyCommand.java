package com.mcserver.discordbot.cross;

import com.mcserver.discordbot.commands.SlashCapable;
import com.mcserver.discordbot.guild.Interactions;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.interactions.commands.OptionMapping;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.build.CommandData;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import net.dv8tion.jda.api.interactions.commands.build.OptionData;
import net.dv8tion.jda.api.interactions.commands.build.SubcommandData;

/** {@code /notify}: a member's own choices about private messages. It only ever touches the person who runs it. */
public final class NotifyCommand implements CrossCommand, SlashCapable {

    private final CrossContext ctx;
    private final NotifyStore store;
    private final Notifier notifier;

    public NotifyCommand(CrossContext ctx, NotifyStore store, Notifier notifier) {
        this.ctx = ctx;
        this.store = store;
        this.notifier = notifier;
    }

    @Override public String getName() { return "notify"; }
    @Override public String getDescription() { return "Choose which Minecraft events the bot messages you about"; }
    @Override public String getUsage() { return "/notify <show|set|hours>"; }
    @Override public String getExample() { return "/notify set about:mail on:true"; }

    @Override
    public CommandData getSlashData() {
        OptionData about = new OptionData(OptionType.STRING, "about", "Which messages", true).addChoice("everything", "ALL");
        for (NotifyKind k : NotifyKind.values()) about.addChoice(k.label(), k.name());
        return Commands.slash("notify", "Choose which Minecraft events the bot messages you about").addSubcommands(
                new SubcommandData("show", "Show your choices"),
                new SubcommandData("set", "Switch messages on or off").addOptions(about,
                        new OptionData(OptionType.BOOLEAN, "on", "Send them or not", true)),
                new SubcommandData("hours", "Quiet hours, and whether to message you while you play").addOptions(
                        new OptionData(OptionType.INTEGER, "quiet_from", "First quiet hour, UTC (0-23)", false).setRequiredRange(0, 23),
                        new OptionData(OptionType.INTEGER, "quiet_to", "Hour messages start again, UTC (0-23)", false).setRequiredRange(0, 23),
                        new OptionData(OptionType.BOOLEAN, "no_quiet", "Remove your quiet hours", false),
                        new OptionData(OptionType.BOOLEAN, "only_offline", "Only message me while I'm not on the Minecraft server", false)));
    }

    @Override
    public void executeSlash(SlashCommandInteractionEvent event) {
        if (ctx.guildOf(event, CrossModules.NOTIFY) == null) return;
        String me = event.getUser().getId();
        String sub = event.getSubcommandName() == null ? "show" : event.getSubcommandName();
        if (sub.equals("set")) {
            String about = event.getOption("about", OptionMapping::getAsString);
            boolean on = event.getOption("on", false, OptionMapping::getAsBoolean);
            for (NotifyKind k : NotifyKind.values()) if (about.equals("ALL") || about.equals(k.name())) store.choose(me, k, on);
            if (!on && about.equals("ALL")) store.clear(me);
        } else if (sub.equals("hours")) {
            NotifyStore.Settings s = store.settings(me);
            Integer from = event.getOption("quiet_from", s.quietFrom(), OptionMapping::getAsInt);
            Integer to = event.getOption("quiet_to", s.quietTo(), OptionMapping::getAsInt);
            if (event.getOption("no_quiet", false, OptionMapping::getAsBoolean)) {
                from = null;
                to = null;
            }
            if ((from == null) != (to == null)) {
                Interactions.reply(event, "Give both quiet hours, for example `quiet_from:22 quiet_to:7`. They are in UTC; it is now <t:"
                        + CrossContext.now() + ":t> for you and " + java.time.LocalTime.now(java.time.ZoneOffset.UTC).getHour() + ":00 in UTC.");
                return;
            }
            store.saveSettings(me, new NotifyStore.Settings(event.getOption("only_offline", s.offlineOnly(), OptionMapping::getAsBoolean), from, to));
        }
        show(event, me);
    }

    private void show(SlashCommandInteractionEvent event, String me) {
        StringBuilder sb = new StringBuilder("The bot messages you about:\n");
        for (NotifyKind k : NotifyKind.values()) {
            sb.append(notifier.wants(me, k) ? "🟢 " : "⚪ ").append(k.label())
                    .append(ctx.setting(k.settingKey()) ? "" : " (switched off by the server owner)").append('\n');
        }
        NotifyStore.Settings s = store.settings(me);
        sb.append("Quiet hours (UTC): ").append(s.quietFrom() == null ? "none" : s.quietFrom() + ":00 to " + s.quietTo() + ":00")
                .append("\nWhile you play: ").append(s.offlineOnly() ? "no messages, except appeals and events" : "messages too");
        if (ctx.links.getUuidByDiscordId(me) == null) sb.append("\n⚠️ You aren't linked, so only event messages can reach you. Use `/link`.");
        sb.append("\nYour DMs must be open for this server's members.");
        Interactions.reply(event, sb.toString());
    }
}
