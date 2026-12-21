package com.mcserver.discordbot.cross;

import com.mcserver.discordbot.commands.SlashCapable;
import com.mcserver.discordbot.admin.ServerBridge;
import com.mcserver.discordbot.admin.Tier;
import com.mcserver.discordbot.bridge.BridgeFormat;
import com.mcserver.discordbot.game.mod.Sanction;
import com.mcserver.discordbot.game.stats.StatsStore;
import com.mcserver.discordbot.game.util.Durations;
import com.mcserver.discordbot.game.util.Money;
import com.mcserver.discordbot.guild.Staff;
import com.mcserver.discordbot.guild.profile.ProfileStore;
import com.mcserver.discordbot.linking.SkinRender;
import com.mcserver.discordbot.util.EmbedUtil;
import net.dv8tion.jda.api.EmbedBuilder;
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
 * {@code /player}: the shared profile of a player. {@code view} respects what the player chose in
 * {@code /account privacy} and {@code /profile}; {@code lookup} is for staff and shows the link and its history.
 */
public final class PlayerCommand implements CrossCommand, SlashCapable {

    /** The same answer for "not linked", "hidden" and "unknown", so nobody can probe who linked what. */
    private static final String NOTHING = "There is no public player card for that person.";

    private record Live(boolean answered, boolean online, String rank) { }

    private final CrossContext ctx;
    private final AccountStore accounts;
    private final ProfileStore profiles;

    public PlayerCommand(CrossContext ctx, AccountStore accounts) {
        this.ctx = ctx;
        this.accounts = accounts;
        this.profiles = new ProfileStore(ctx.db);
    }

    @Override public String getName() { return "player"; }
    @Override public String getDescription() { return "Show a Minecraft player's card, status and statistics"; }
    @Override public String getUsage() { return "/player <view|lookup|unlink>"; }
    @Override public String getExample() { return "/player view player:Steve"; }

    @Override
    public CommandData getSlashData() {
        OptionData user = new OptionData(OptionType.USER, "user", "A linked Discord member", false);
        OptionData player = new OptionData(OptionType.STRING, "player", "A Minecraft name", false).setMaxLength(40);
        return Commands.slash("player", "Show a Minecraft player's card, status and statistics").addSubcommands(
                new SubcommandData("view", "Show a player card (yours when you pick nobody)").addOptions(user, player),
                new SubcommandData("lookup", "Staff: show who a player is on both sides and the link history").addOptions(user, player),
                new SubcommandData("unlink", "Staff: remove a player's link").addOptions(user, player,
                        new OptionData(OptionType.STRING, "reason", "Why, for the audit log", false).setMaxLength(150)));
    }

    @Override
    public void executeSlash(SlashCommandInteractionEvent event) {
        Guild guild = ctx.guildOf(event, CrossModules.CARDS);
        if (guild == null) return;
        String sub = event.getSubcommandName() == null ? "view" : event.getSubcommandName();
        Member member = event.getMember();
        ctx.answer(event, () -> switch (sub) {
            case "lookup" -> lookup(event, member);
            case "unlink" -> unlink(event, guild, member);
            default -> view(event, guild);
        });
    }

    private CrossContext.Reply view(SlashCommandInteractionEvent event, Guild guild) {
        User user = event.getOption("user", OptionMapping::getAsUser);
        boolean byName = user == null && event.getOption("player") != null;
        String viewer = event.getUser().getId();
        CrossContext.Person p = user == null && !byName ? ctx.byDiscord(viewer) : ctx.person(event);
        if (p == null) {
            return CrossContext.Reply.of(user == null && !byName ? "Your account isn't linked. Use `/link` first, or pick a player." : NOTHING);
        }
        boolean self = viewer.equals(p.discordId());
        AccountStore.Privacy privacy = accounts.privacy(p.uuid());
        boolean minecraftShownHere = p.discordId() == null || profiles.get(guild.getId(), p.discordId()).showMinecraft();
        if (!self && !CardRules.mayView(privacy, byName, minecraftShownHere)) return CrossContext.Reply.of(NOTHING);
        EmbedBuilder card = card(p, self || privacy.showsBalance());
        boolean showDiscord = p.discordId() != null && (self || privacy.discord() && minecraftShownHere || !byName);
        if (showDiscord) card.addField("Discord", "<@" + p.discordId() + ">", true);
        return CrossContext.Reply.of(card.build());
    }

    private CrossContext.Reply lookup(SlashCommandInteractionEvent event, Member member) {
        if (!Staff.isModerator(member, ctx.config)) return CrossContext.Reply.of("Only staff can look players up.");
        CrossContext.Person p = ctx.person(event);
        User user = event.getOption("user", OptionMapping::getAsUser);
        if (p == null) {
            if (user == null) return CrossContext.Reply.of("Pick a member or type the name of a player who has joined before.");
            return CrossContext.Reply.of(user.getAsMention() + " isn't linked.\nHistory:\n"
                    + AccountCommand.historyText(ctx, ctx.links.historyOf(user.getId(), 10)));
        }
        EmbedBuilder card = card(p, ctx.tier(member).atLeast(Tier.HELPER));
        card.addField("Discord", p.discordId() == null ? "not linked" : "<@" + p.discordId() + ">", true);
        card.addField("UUID", "`" + p.uuid() + "`", false);
        if (ctx.running("moderation")) {
            Sanction ban = ctx.game.sanctions().activeBan(p.uuid(), CrossContext.now());
            card.addField("Minecraft ban", ban == null ? "none" : CrossContext.clip("B" + ban.id() + ": " + BridgeFormat.escapeMarkdown(ban.reason()), 200), true);
        }
        card.addField("Link history", CrossContext.clip(AccountCommand.historyText(ctx, ctx.links.history(p.uuid(), 8)), 1000), false);
        return CrossContext.Reply.of(card.build());
    }

    private CrossContext.Reply unlink(SlashCommandInteractionEvent event, Guild guild, Member member) {
        if (!ctx.tier(member).atLeast(Tier.ADMIN)) return CrossContext.Reply.of(CrossContext.needs(Tier.ADMIN));
        CrossContext.Person p = ctx.person(event);
        if (p == null || p.discordId() == null) return CrossContext.Reply.of("That player isn't linked.");
        String reason = event.getOption("reason", "", OptionMapping::getAsString);
        ctx.links.staffUnlink(p.uuid(), ctx.actorName(event.getUser()));
        ctx.effects.applyUnlink(p.discordId());
        ctx.effects.dm(p.discordId(), "Staff of **" + guild.getName() + "** removed the link between your Discord account and **"
                + BridgeFormat.escapeMarkdown(p.name()) + "**.");
        ctx.audit(guild, event.getUser(), "account.unlink", p.name(), p.discordId() + (reason.isBlank() ? "" : " - " + reason));
        return CrossContext.Reply.of("Unlinked **" + BridgeFormat.escapeMarkdown(p.name()) + "** from <@" + p.discordId()
                + ">. Both can link again at once.");
    }

    private EmbedBuilder card(CrossContext.Person p, boolean balance) {
        Live live = live(p);
        StatsStore.PlayerStats stats = ctx.running("stats") ? ctx.game.stats().find(p.uuid()) : null;
        EmbedBuilder e = EmbedUtil.base().setTitle(BridgeFormat.escapeMarkdown(p.name())).setThumbnail(SkinRender.avatar(p.uuid(), 64));
        String status = !live.answered() ? "unknown (the server didn't answer)" : live.online() ? "🟢 online"
                : stats == null ? "offline" : "offline, last seen <t:" + stats.lastSeen() + ":R>";
        e.addField("Status", status, true);
        if (live.rank() != null) e.addField("Rank", BridgeFormat.escapeMarkdown(BridgeFormat.stripLegacyCodes(live.rank())), true);
        if (stats != null) {
            e.addField("Playtime", Durations.format(stats.playtimeSeconds()), true);
            e.addField("Kills / deaths", stats.kills() + " / " + stats.deaths(), true);
            e.addField("First joined", "<t:" + stats.firstJoin() + ":D>", true);
        }
        if (balance && ctx.running("economy")) {
            Long cents = ctx.game.economy().store().find(p.uuid());
            if (cents != null) e.addField("Balance", Money.format(cents, ctx.game.config().currencySymbol()), true);
        }
        return e;
    }

    /** A vanished player is shown as offline. The rank is only known while the player is online. */
    private Live live(CrossContext.Person p) {
        try {
            return ctx.bridge.callSyncBlocking(() -> {
                Player online = Bukkit.getPlayer(p.uuid());
                if (online == null || ctx.game.staff().isVanished(p.uuid())) return new Live(true, false, null);
                return new Live(true, true, ctx.game.ranks().rankOf(online).map(r -> r.display()).orElse(null));
            });
        } catch (ServerBridge.ServerCallException e) {
            return new Live(false, false, null);
        }
    }
}
