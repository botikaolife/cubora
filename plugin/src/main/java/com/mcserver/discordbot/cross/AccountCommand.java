package com.mcserver.discordbot.cross;

import com.mcserver.discordbot.commands.SlashCapable;
import com.mcserver.discordbot.bridge.BridgeFormat;
import com.mcserver.discordbot.guild.Interactions;
import com.mcserver.discordbot.linking.LinkStore;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.interactions.commands.OptionMapping;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.build.CommandData;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import net.dv8tion.jda.api.interactions.commands.build.OptionData;
import net.dv8tion.jda.api.interactions.commands.build.SubcommandData;

import java.util.List;

/** {@code /account}: a member's own link, its history and what others may see. It never touches anyone else's data. */
public final class AccountCommand implements CrossCommand, SlashCapable {

    private final CrossContext ctx;
    private final AccountStore accounts;

    public AccountCommand(CrossContext ctx, AccountStore accounts) {
        this.ctx = ctx;
        this.accounts = accounts;
    }

    @Override public String getName() { return "account"; }
    @Override public String getDescription() { return "Your linked Minecraft account, its history and your privacy"; }
    @Override public String getUsage() { return "/account <view|privacy|history>"; }
    @Override public String getExample() { return "/account privacy balance:true"; }

    @Override
    public CommandData getSlashData() {
        return Commands.slash("account", "Your linked Minecraft account, its history and your privacy").addSubcommands(
                new SubcommandData("view", "Show your linked account and privacy settings"),
                new SubcommandData("privacy", "Choose what others can see about you").addOptions(
                        new OptionData(OptionType.BOOLEAN, "card", "Others may open your player card", false),
                        new OptionData(OptionType.BOOLEAN, "discord", "Your card shows your Discord account", false),
                        new OptionData(OptionType.BOOLEAN, "balance", "Others may see your balance", false)),
                new SubcommandData("history", "Show when your account was linked and unlinked"));
    }

    @Override
    public void executeSlash(SlashCommandInteractionEvent event) {
        Guild guild = ctx.guildOf(event, CrossModules.ACCOUNTS);
        if (guild == null) return;
        String me = event.getUser().getId();
        String sub = event.getSubcommandName() == null ? "view" : event.getSubcommandName();
        if (sub.equals("history")) {
            StringBuilder sb = new StringBuilder();
            for (LinkStore.HistoryRow row : ctx.links.historyOf(me, 15)) sb.append(historyLine(ctx, row, false)).append('\n');
            Interactions.reply(event, sb.isEmpty() ? "Your Discord account has never been linked." : sb.toString());
            return;
        }
        CrossContext.Person p = ctx.byDiscord(me);
        if (p == null) {
            Interactions.reply(event, "Your Discord account isn't linked. Use `/link` to connect your Minecraft account.");
            return;
        }
        AccountStore.Privacy privacy = accounts.privacy(p.uuid());
        if (sub.equals("privacy")) {
            Boolean card = event.getOption("card", OptionMapping::getAsBoolean);
            Boolean discord = event.getOption("discord", OptionMapping::getAsBoolean);
            Boolean balance = event.getOption("balance", OptionMapping::getAsBoolean);
            privacy = new AccountStore.Privacy(card == null ? privacy.card() : card, discord == null ? privacy.discord() : discord,
                    balance == null ? privacy.balance() : balance);
            accounts.setPrivacy(p.uuid(), privacy);
        }
        Interactions.reply(event, "Linked to **" + BridgeFormat.escapeMarkdown(p.name()) + "** since <t:" + ctx.links.linkedAt(p.uuid()) + ":D>.\n"
                + "Others can open your player card: " + yes(privacy.card()) + "\n"
                + "Your card shows your Discord account: " + yes(privacy.discord()) + "\n"
                + "Others can see your balance: " + yes(privacy.showsBalance()) + "\n"
                + "Change these with `/account privacy`. Staff can always look up a link.");
    }

    private static String yes(boolean on) {
        return on ? "yes" : "no";
    }

    /** One history line. Staff also see which Discord account it was and who did it. */
    static String historyLine(CrossContext ctx, LinkStore.HistoryRow row, boolean staff) {
        String name = ctx.links.getUsername(row.uuid());
        String what = switch (row.action()) {
            case "LINK" -> "linked to";
            case "REPLACED" -> "replaced by a newer link; was";
            case "STAFF_UNLINK" -> "unlinked by staff from";
            default -> "unlinked from";
        };
        return "<t:" + row.at() + ":f> " + (staff ? "<@" + row.discordId() + "> " : "") + what + " **"
                + BridgeFormat.escapeMarkdown(name == null ? row.uuid().toString() : name) + "**"
                + (staff && row.action().equals("STAFF_UNLINK") ? " (" + BridgeFormat.escapeMarkdown(row.actor()) + ")" : "");
    }

    static String historyText(CrossContext ctx, List<LinkStore.HistoryRow> rows) {
        StringBuilder sb = new StringBuilder();
        for (LinkStore.HistoryRow row : rows) sb.append(historyLine(ctx, row, true)).append('\n');
        return sb.isEmpty() ? "none" : sb.toString();
    }
}
