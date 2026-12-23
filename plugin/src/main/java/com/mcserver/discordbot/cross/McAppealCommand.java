package com.mcserver.discordbot.cross;

import com.mcserver.discordbot.commands.SlashCapable;
import com.mcserver.discordbot.admin.Tier;
import com.mcserver.discordbot.bridge.BridgeFormat;
import com.mcserver.discordbot.game.mod.AppealStore;
import com.mcserver.discordbot.game.mod.Punishment;
import com.mcserver.discordbot.game.mod.Sanction;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.util.Tasks;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.interactions.commands.OptionMapping;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.build.CommandData;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import net.dv8tion.jda.api.interactions.commands.build.OptionData;
import net.dv8tion.jda.api.interactions.commands.build.SubcommandData;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/**
 * {@code /mcappeal}: a linked player appeals their own Minecraft punishment from Discord, which also works while they
 * are banned from Minecraft. Staff decide here or in Minecraft with {@code /appeals}; it is the same list.
 */
public final class McAppealCommand implements CrossCommand, SlashCapable {

    private final CrossContext ctx;

    public McAppealCommand(CrossContext ctx) {
        this.ctx = ctx;
    }

    @Override public String getName() { return "mcappeal"; }
    @Override public String getDescription() { return "Appeal a Minecraft ban, mute or warning"; }
    @Override public String getUsage() { return "/mcappeal <cases|submit|list|accept|deny>"; }
    @Override public String getExample() { return "/mcappeal submit case:B12 text:It was my brother"; }
    @Override public String getCategory() { return "Moderation"; }

    @Override
    public CommandData getSlashData() {
        OptionData id = new OptionData(OptionType.INTEGER, "id", "Appeal number", true).setMinValue(1);
        OptionData note = new OptionData(OptionType.STRING, "note", "Told to the player", false).setMaxLength(200);
        return Commands.slash("mcappeal", "Appeal a Minecraft ban, mute or warning").addSubcommands(
                new SubcommandData("cases", "Show your own Minecraft cases and their numbers"),
                new SubcommandData("submit", "Send an appeal to staff").addOptions(
                        new OptionData(OptionType.STRING, "case", "The case number, like B12 or P7", true).setMaxLength(14),
                        new OptionData(OptionType.STRING, "text", "Why it should be lifted", true).setMaxLength(256)),
                new SubcommandData("list", "Staff: show open appeals"),
                new SubcommandData("accept", "Staff: accept an appeal and lift the punishment").addOptions(id, note),
                new SubcommandData("deny", "Staff: deny an appeal").addOptions(id, note));
    }

    @Override
    public void executeSlash(SlashCommandInteractionEvent event) {
        Guild guild = ctx.guildOf(event, CrossModules.APPEALS);
        if (guild == null) return;
        String sub = event.getSubcommandName() == null ? "cases" : event.getSubcommandName();
        Member member = event.getMember();
        ctx.answer(event, () -> {
            if (!ctx.running("appeals")) return CrossContext.Reply.of("Appeals are switched off on the Minecraft server.");
            return switch (sub) {
                case "submit" -> submit(event);
                case "list", "accept", "deny" -> !ctx.tier(member).atLeast(Tier.ADMIN)
                        ? CrossContext.Reply.of(CrossContext.needs(Tier.ADMIN))
                        : sub.equals("list") ? list() : decide(event, guild, sub.equals("accept"));
                default -> cases(event.getUser());
            };
        });
    }

    private CrossContext.Reply cases(User user) {
        CrossContext.Person p = ctx.byDiscord(user.getId());
        if (p == null) return notLinked();
        long now = CrossContext.now();
        StringBuilder sb = new StringBuilder();
        for (Sanction s : ctx.game.sanctions().history(p.uuid())) {
            sb.append("`B").append(s.id()).append("` ").append(s.kind().toLowerCase(java.util.Locale.ROOT)).append(s.activeAt(now) ? " (in force)" : "")
                    .append(", <t:").append(s.createdAt()).append(":d>: ").append(BridgeFormat.escapeMarkdown(s.reason())).append('\n');
        }
        for (Punishment x : ctx.game.mod().history(p.uuid())) {
            sb.append("`P").append(x.id()).append("` ").append(x.kind().name().toLowerCase(java.util.Locale.ROOT)).append(x.active(now) ? " (in force)" : "")
                    .append(", <t:").append(x.createdAt()).append(":d>: ").append(BridgeFormat.escapeMarkdown(x.reason())).append('\n');
        }
        return CrossContext.Reply.of(sb.isEmpty() ? "You have a clean Minecraft record." : "Your Minecraft cases:\n" + sb);
    }

    private static CrossContext.Reply notLinked() {
        return CrossContext.Reply.of("Your Discord account isn't linked to a Minecraft account. If you are banned and never linked, open a ticket or ask staff here.");
    }

    private CrossContext.Reply submit(SlashCommandInteractionEvent event) {
        CrossContext.Person p = ctx.byDiscord(event.getUser().getId());
        if (p == null) return notLinked();
        AppealStore.CaseRef ref = AppealStore.parse(event.getOption("case", OptionMapping::getAsString));
        String text = event.getOption("text", OptionMapping::getAsString).replaceAll("[\\p{Cntrl}\u00a7]", " ").strip();
        if (ref == null) return CrossContext.Reply.of("That isn't a case number. `/mcappeal cases` shows yours, like B12 or P7.");
        if (text.isEmpty()) return CrossContext.Reply.of("Please write why it should be lifted.");
        String error = ctx.game.appeals().submit(p.uuid(), p.name(), ref, CrossContext.clip(text, 256), CrossContext.now());
        if (error != null) return CrossContext.Reply.of(error);
        Tasks.sync(ctx.plugin, () -> {
            for (Player staff : Bukkit.getOnlinePlayers()) {
                if (staff.hasPermission(com.mcserver.discordbot.game.mod.AppealCommands.REVIEW)) Msg.info(staff, p.name() + " appealed case " + ref.text() + " from Discord. /appeals");
            }
        });
        return CrossContext.Reply.of("Your appeal for case " + ref.text() + " was sent to staff."
                + (ctx.running(CrossModules.NOTIFY) ? " Turn on appeal messages with `/notify` to hear the decision." : ""));
    }

    private CrossContext.Reply list() {
        StringBuilder sb = new StringBuilder();
        for (AppealStore.Appeal a : ctx.game.appeals().store().open()) {
            sb.append("**#").append(a.id()).append("** ").append(BridgeFormat.escapeMarkdown(a.playerName())).append(", case ").append(a.caseRef())
                    .append(", <t:").append(a.createdAt()).append(":R>: ").append(BridgeFormat.escapeMarkdown(a.body())).append('\n');
        }
        return CrossContext.Reply.of(sb.isEmpty() ? "No open appeals." : sb.toString());
    }

    private CrossContext.Reply decide(SlashCommandInteractionEvent event, Guild guild, boolean accept) {
        long id = event.getOption("id", 0L, OptionMapping::getAsLong);
        String note = event.getOption("note", OptionMapping::getAsString);
        AppealStore.Appeal open = ctx.game.appeals().store().get(id);
        CrossContext.Person me = ctx.byDiscord(event.getUser().getId());
        if (open != null && me != null && open.player().equals(me.uuid())) return CrossContext.Reply.of("You can't decide your own appeal.");
        AppealStore.Appeal a = ctx.game.appeals().decide(id, accept, ctx.actorName(event.getUser()), note, CrossContext.now());
        if (a == null) return CrossContext.Reply.of("Appeal #" + id + " is not open.");
        ctx.audit(guild, event.getUser(), accept ? "appeal-accept" : "appeal-deny", a.playerName(), a.caseRef() + (note == null ? "" : " - " + note));
        Tasks.sync(ctx.plugin, () -> {
            Player p = Bukkit.getPlayer(a.player());
            if (p != null) Msg.info(p, "Your appeal for case " + a.caseRef() + " was " + (accept ? "accepted" : "denied") + (note == null ? "." : ": " + note));
        });
        return CrossContext.Reply.of("Appeal #" + id + (accept ? " accepted; case " + a.caseRef() + " was lifted." : " denied."));
    }
}
