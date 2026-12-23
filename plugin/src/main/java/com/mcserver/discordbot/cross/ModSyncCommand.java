package com.mcserver.discordbot.cross;

import com.mcserver.discordbot.commands.SlashCapable;
import com.mcserver.discordbot.admin.Tier;
import com.mcserver.discordbot.bridge.BridgeFormat;
import com.mcserver.discordbot.game.mod.ModView;
import com.mcserver.discordbot.game.mod.Punishment;
import com.mcserver.discordbot.game.mod.Sanction;
import com.mcserver.discordbot.guild.Interactions;
import com.mcserver.discordbot.guild.Staff;
import com.mcserver.discordbot.util.ModerationStore;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.interactions.commands.OptionMapping;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.build.CommandData;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import net.dv8tion.jda.api.interactions.commands.build.OptionData;
import net.dv8tion.jda.api.interactions.commands.build.SubcommandData;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** {@code /modsync}: one history for both sides, and the switches for copying bans and mutes. */
public final class ModSyncCommand implements CrossCommand, SlashCapable {

    private record Line(long at, String text) { }

    private final CrossContext ctx;
    private final ModerationStore cases;

    public ModSyncCommand(CrossContext ctx, ModerationStore cases) {
        this.ctx = ctx;
        this.cases = cases;
    }

    @Override public String getName() { return "modsync"; }
    @Override public String getDescription() { return "One moderation history for Discord and Minecraft, and ban or mute sync"; }
    @Override public String getUsage() { return "/modsync <history|settings>"; }
    @Override public String getExample() { return "/modsync history user:@Steve"; }
    @Override public String getCategory() { return "Moderation"; }

    @Override
    public CommandData getSlashData() {
        return Commands.slash("modsync", "One moderation history for Discord and Minecraft, and ban or mute sync").addSubcommands(
                new SubcommandData("history", "Show a person's cases from both sides").addOptions(
                        new OptionData(OptionType.USER, "user", "A Discord user", false),
                        new OptionData(OptionType.STRING, "player", "Or a Minecraft name", false).setMaxLength(40)),
                new SubcommandData("settings", "Show or change what is copied to the other side").addOptions(
                        new OptionData(OptionType.BOOLEAN, "bans_to_discord", "Minecraft bans also ban on Discord", false),
                        new OptionData(OptionType.BOOLEAN, "mutes_to_discord", "Minecraft mutes also time out on Discord", false),
                        new OptionData(OptionType.BOOLEAN, "bans_to_minecraft", "Discord bans also ban in Minecraft", false),
                        new OptionData(OptionType.BOOLEAN, "mutes_to_minecraft", "Discord mutes also mute in Minecraft", false)));
    }

    @Override
    public void executeSlash(SlashCommandInteractionEvent event) {
        Guild guild = ctx.guildOf(event, CrossModules.MODSYNC);
        if (guild == null) return;
        if ("settings".equals(event.getSubcommandName())) {
            settings(event, guild);
            return;
        }
        if (!Staff.isModerator(event.getMember(), ctx.config)) {
            Interactions.reply(event, "Only moderators can read histories.");
            return;
        }
        ctx.answer(event, () -> history(event, guild));
    }

    private void settings(SlashCommandInteractionEvent event, Guild guild) {
        if (!Staff.isManager(event.getMember()) || !ctx.tier(event.getMember()).atLeast(Tier.ADMIN)) {
            Interactions.reply(event, "You need Manage Server and the **admin** server tier to change moderation sync.");
            return;
        }
        StringBuilder sb = new StringBuilder();
        String[][] switches = {{"bans_to_discord", ModSync.BANS_TO_DISCORD, "Minecraft bans → Discord"},
                {"mutes_to_discord", ModSync.MUTES_TO_DISCORD, "Minecraft mutes → Discord timeouts (28 days at most)"},
                {"bans_to_minecraft", ModSync.BANS_TO_MINECRAFT, "Discord bans → Minecraft"},
                {"mutes_to_minecraft", ModSync.MUTES_TO_MINECRAFT, "Discord mutes → Minecraft"}};
        List<String> changed = new ArrayList<>();
        for (String[] s : switches) {
            Boolean want = event.getOption(s[0], OptionMapping::getAsBoolean);
            if (want != null) {
                ctx.config.setFlag(guild.getId(), s[1], want);
                changed.add(s[0] + "=" + want);
            }
            sb.append(ctx.config.flag(guild.getId(), s[1], false) ? "🟢 " : "⚪ ").append(s[2]).append('\n');
        }
        if (!changed.isEmpty()) ctx.audit(guild, event.getUser(), "modsync.settings", "", String.join(", ", changed));
        sb.append("\nOnly linked players are affected. The person who punished must be allowed to do the same on the other side.");
        if (!ctx.running("moderation")) sb.append("\n⚠️ The Minecraft moderation module is off, so nothing is copied to Minecraft.");
        Interactions.reply(event, sb.toString());
    }

    private CrossContext.Reply history(SlashCommandInteractionEvent event, Guild guild) {
        User user = event.getOption("user", OptionMapping::getAsUser);
        CrossContext.Person p = ctx.person(event);
        String discordId = user != null ? user.getId() : p == null ? null : p.discordId();
        if (p == null && discordId == null) return CrossContext.Reply.of("Pick a member or type the name of a player who has joined before.");
        List<Line> lines = new ArrayList<>();
        if (discordId != null) {
            for (ModerationStore.Case c : cases.recentCases(guild.getId(), discordId, 15)) {
                long at;
                try {
                    at = Instant.parse(c.createdAt()).getEpochSecond();
                } catch (RuntimeException e) {
                    at = 0;
                }
                lines.add(new Line(at, "💬 #" + c.id() + " " + c.type() + " by " + c.moderator() + ": " + c.reason() + (c.revoked() ? " (cleared)" : "")));
            }
        }
        if (p != null) {
            long now = CrossContext.now();
            for (Sanction s : ctx.game.sanctions().history(p.uuid())) lines.add(new Line(s.createdAt(), "⛏️ " + s.line(now)));
            for (Punishment x : ctx.game.mod().history(p.uuid())) lines.add(new Line(x.createdAt(), "⛏️ P" + ModView.row(x, now).replaceFirst("^#", "")));
        }
        String who = (p == null ? "" : "**" + BridgeFormat.escapeMarkdown(p.name()) + "** ") + (discordId == null ? "(not linked)" : "<@" + discordId + ">");
        if (lines.isEmpty()) return CrossContext.Reply.of(who + " has a clean record on both sides.");
        lines.sort(Comparator.comparingLong(Line::at).reversed());
        StringBuilder sb = new StringBuilder("Record of ").append(who).append(" (💬 Discord, ⛏️ Minecraft), newest first:\n");
        for (Line line : lines.subList(0, Math.min(20, lines.size()))) {
            sb.append(CrossContext.clip(BridgeFormat.escapeMarkdown(BridgeFormat.stripLegacyCodes(line.text())), 180)).append('\n');
        }
        return CrossContext.Reply.of(sb.toString());
    }
}
