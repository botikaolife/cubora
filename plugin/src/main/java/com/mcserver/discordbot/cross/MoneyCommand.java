package com.mcserver.discordbot.cross;

import com.mcserver.discordbot.commands.SlashCapable;
import com.mcserver.discordbot.admin.Tier;
import com.mcserver.discordbot.bridge.BridgeFormat;
import com.mcserver.discordbot.game.economy.EconomyStore;
import com.mcserver.discordbot.game.util.Money;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.util.Tasks;
import com.mcserver.discordbot.guild.Interactions;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent;
import net.dv8tion.jda.api.interactions.commands.OptionMapping;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.build.CommandData;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import net.dv8tion.jda.api.interactions.commands.build.OptionData;
import net.dv8tion.jda.api.interactions.commands.build.SubcommandData;
import net.dv8tion.jda.api.interactions.components.buttons.Button;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.OptionalLong;

/**
 * {@code /money}: the Minecraft balance on Discord. Reading is always the linked player's own data, unless the other
 * player shows their balance. Paying, and staff giving or taking money, are off until the owner allows them; both ask
 * for a button press first and check everything again when it is pressed.
 */
public final class MoneyCommand implements CrossCommand, SlashCapable, Interactions.Handler {

    public static final String KEY = "money";
    static final String NOTE = "Paid from Discord";

    /** {@code action} is pay, give or take. {@code from} is null for staff actions. */
    private record Order(String action, String guildId, CrossContext.Person from, CrossContext.Person to, long cents) { }

    private final CrossContext ctx;
    private final AccountStore accounts;
    private final PaymentStore payments;
    private final Confirmations<Order> waiting = new Confirmations<>();
    /** Held from the limit check to the payment, so two quick confirmations can't both pass it. */
    private final Object payLock = new Object();

    public MoneyCommand(CrossContext ctx, AccountStore accounts, PaymentStore payments) {
        this.ctx = ctx;
        this.accounts = accounts;
        this.payments = payments;
    }

    @Override public String getName() { return "money"; }
    @Override public String getDescription() { return "Your Minecraft balance, history and payments"; }
    @Override public String getUsage() { return "/money <balance|history|top|pay|give|take>"; }
    @Override public String getExample() { return "/money pay amount:50 user:@Steve"; }

    @Override
    public CommandData getSlashData() {
        OptionData user = new OptionData(OptionType.USER, "user", "A linked Discord member", false);
        OptionData player = new OptionData(OptionType.STRING, "player", "Or a Minecraft name", false).setMaxLength(40);
        OptionData amount = new OptionData(OptionType.STRING, "amount", "Like 50, 12.50 or 2k", true).setMaxLength(20);
        return Commands.slash("money", "Your Minecraft balance, history and payments").addSubcommands(
                new SubcommandData("balance", "Show your balance, or one that a player shows").addOptions(user, player),
                new SubcommandData("history", "Show your latest transactions").addOptions(
                        new OptionData(OptionType.INTEGER, "page", "Page number", false).setRequiredRange(1, 1000)),
                new SubcommandData("top", "Show the richest players"),
                new SubcommandData("pay", "Pay another player").addOptions(amount, user, player),
                new SubcommandData("give", "Admin: give a player money").addOptions(amount, user, player),
                new SubcommandData("take", "Admin: take money from a player").addOptions(amount, user, player));
    }

    private String money(long cents) {
        return Money.format(cents, ctx.game.config().currencySymbol());
    }

    private static String bold(String name) {
        return "**" + BridgeFormat.escapeMarkdown(name) + "**";
    }

    @Override
    public void executeSlash(SlashCommandInteractionEvent event) {
        Guild guild = ctx.guildOf(event, CrossModules.MONEY);
        if (guild == null) return;
        String sub = event.getSubcommandName() == null ? "balance" : event.getSubcommandName();
        Member member = event.getMember();
        ctx.answer(event, () -> {
            if (!ctx.running("economy")) return CrossContext.Reply.of("The economy is switched off on the Minecraft server.");
            return switch (sub) {
                case "history" -> history(event);
                case "top" -> top();
                case "pay" -> order(event, guild, member, "pay");
                case "give", "take" -> order(event, guild, member, sub);
                default -> balance(event);
            };
        });
    }

    private static CrossContext.Reply notLinked() {
        return CrossContext.Reply.of("Your account isn't linked. Use `/link` to connect your Minecraft account.");
    }

    private CrossContext.Reply balance(SlashCommandInteractionEvent event) {
        boolean other = event.getOption("user") != null || event.getOption("player") != null;
        CrossContext.Person p = other ? ctx.person(event) : ctx.byDiscord(event.getUser().getId());
        if (!other && p == null) return notLinked();
        boolean self = p != null && event.getUser().getId().equals(p.discordId());
        if (p == null || !self && !accounts.privacy(p.uuid()).showsBalance()) return CrossContext.Reply.of("That player doesn't show their balance.");
        Long cents = ctx.game.economy().store().find(p.uuid());
        return CrossContext.Reply.of(bold(p.name()) + ": " + money(cents == null ? ctx.game.economy().startingCents() : cents));
    }

    private CrossContext.Reply history(SlashCommandInteractionEvent event) {
        CrossContext.Person p = ctx.byDiscord(event.getUser().getId());
        if (p == null) return notLinked();
        int page = event.getOption("page", 1, OptionMapping::getAsInt);
        List<EconomyStore.LogEntry> rows = ctx.game.economy().store().history(p.uuid(), 10, (page - 1) * 10);
        if (rows.isEmpty()) return CrossContext.Reply.of(page == 1 ? "You have no transactions yet." : "There is nothing on that page.");
        StringBuilder sb = new StringBuilder("Your transactions (page ").append(page).append("):\n");
        for (EconomyStore.LogEntry e : rows) {
            boolean in = e.toUuid().equals(p.uuid().toString());
            String other = in ? e.fromName() : e.toName();
            sb.append("<t:").append(e.createdAt()).append(":d> ").append(in ? "🟢 +" : "🔴 -").append(money(e.amount())).append(' ')
                    .append(e.type().toLowerCase(java.util.Locale.ROOT).replace('_', ' '))
                    .append(other == null || other.isBlank() ? "" : (in ? " from " : " to ") + BridgeFormat.escapeMarkdown(other)).append('\n');
        }
        return CrossContext.Reply.of(sb.toString());
    }

    private CrossContext.Reply top() {
        if (!ctx.setting("discordmoney.top")) return CrossContext.Reply.of("The top list is switched off here.");
        StringBuilder sb = new StringBuilder("Richest players:\n");
        int place = 0;
        for (EconomyStore.TopEntry e : ctx.game.economy().store().top(10, 0)) {
            boolean hidden = accounts.privacy(e.uuid()).hidesBalance();
            sb.append(++place).append(". ").append(hidden ? "*hidden*" : bold(e.name()) + " " + money(e.balance())).append('\n');
        }
        return CrossContext.Reply.of(place == 0 ? "Nobody has an account yet." : sb.toString());
    }

    // ---- paying and staff changes ------------------------------------------------------------------------------------

    private CrossContext.Reply order(SlashCommandInteractionEvent event, Guild guild, Member member, String action) {
        boolean pay = action.equals("pay");
        CrossContext.Person from = pay ? ctx.byDiscord(event.getUser().getId()) : null;
        if (pay && from == null) return notLinked();
        CrossContext.Person to = ctx.person(event);
        if (to == null) return CrossContext.Reply.of("Pick a linked member, or type the name of a player who has joined before.");
        OptionalLong cents = Money.parse(event.getOption("amount", OptionMapping::getAsString));
        if (cents.isEmpty()) return CrossContext.Reply.of("That isn't a valid amount. Use a positive number like 50, 12.50 or 2k.");
        Order o = new Order(action, guild.getId(), from, to, cents.getAsLong());
        String problem = problem(o, member, event.getUser());
        if (problem != null) return CrossContext.Reply.of(problem);
        String token = waiting.ask(event.getUser().getId(), o);
        String text = switch (action) {
            case "pay" -> "Pay " + bold(to.name()) + " **" + money(o.cents()) + "**? You have " + money(balanceOf(from)) + ". This can't be undone.";
            case "give" -> "Give " + bold(to.name()) + " **" + money(o.cents()) + "** of new money?";
            default -> "Take **" + money(o.cents()) + "** from " + bold(to.name()) + "? They have " + money(balanceOf(to)) + ".";
        };
        return new CrossContext.Reply(text + "\nThe button works for one minute.", null, List.of(
                Button.success(Interactions.id(KEY, "yes", token), "Confirm"), Button.secondary(Interactions.id(KEY, "no", token), "Cancel")));
    }

    private long balanceOf(CrossContext.Person p) {
        Long cents = ctx.game.economy().store().find(p.uuid());
        return cents == null ? ctx.game.economy().startingCents() : cents;
    }

    /** Every rule, checked when the order is made and again when it is confirmed. Null when it may go ahead. */
    private String problem(Order o, Member member, User user) {
        if (!o.action().equals("pay")) {
            if (!ctx.setting("discordmoney.staff")) return "Changing balances from Discord is switched off (`discordmoney.staff`).";
            return ctx.tier(member).atLeast(Tier.ADMIN) ? null : CrossContext.needs(Tier.ADMIN);
        }
        if (!ctx.setting("discordmoney.pay")) return "Paying from Discord is switched off on this server. Use `/pay` in Minecraft.";
        CrossContext.Person now = ctx.byDiscord(user.getId());
        if (now == null || !now.uuid().equals(o.from().uuid())) return "Your linked account changed. Start again.";
        if (o.from().uuid().equals(o.to().uuid())) return "You can't pay yourself.";
        long minimum = Math.max(1, Math.round(ctx.game.config().decimal("economy.min-payment", 0.01) * 100));
        if (o.cents() < minimum) return "The minimum payment is " + money(minimum) + ".";
        if (ctx.running("moderation") && ctx.game.sanctions().activeBan(o.from().uuid(), CrossContext.now()) != null) return "You can't pay while you are banned from the Minecraft server.";
        String limit = overLimit(o);
        if (limit != null) return limit;
        boolean receiverMustBeOnline = ctx.game.config().bool("economy.pay-requires-online", false);
        String online = ctx.bridge.callSyncBlocking(() -> {
            Player payer = Bukkit.getPlayer(o.from().uuid());
            // The /pay permission can only be read while the player is online.
            if (payer != null && !payer.hasPermission("minecord.pay")) return "You don't have permission to pay players on the Minecraft server.";
            if (payer == null && !ctx.setting("discordmoney.pay-offline")) return "Join the Minecraft server first; paying while you are offline is switched off.";
            if (receiverMustBeOnline && Bukkit.getPlayer(o.to().uuid()) == null) return "That player must be online to receive money.";
            return "";
        });
        if (!online.isEmpty()) return online;
        long have = balanceOf(o.from());
        return have < o.cents() ? "You only have " + money(have) + "." : null;
    }

    private String overLimit(Order o) {
        long limit = ctx.game.settings().getInt("discordmoney.daily-limit") * 100;
        if (limit <= 0) return null;
        long left = limit - payments.paidSince(o.from().uuid(), CrossContext.now() - 86_400);
        return o.cents() <= left ? null : "That is over the daily limit for payments from Discord. You can still pay " + money(Math.max(0, left)) + " today.";
    }

    @Override
    public void button(ButtonInteractionEvent event, String[] args) {
        Guild guild = event.getGuild();
        if (guild == null || args.length < 2) return;
        Order o = waiting.take(event.getUser().getId(), args[1]);
        event.editComponents(List.of()).queue(ok -> { }, err -> { });
        if (o == null || !o.guildId().equals(guild.getId())) {
            Interactions.reply(event, "That was already used or is too old. Nothing happened; start again.");
            return;
        }
        if (!args[0].equals("yes")) {
            Interactions.reply(event, "Cancelled. Nothing was paid.");
            return;
        }
        Member member = event.getMember();
        ctx.run(() -> {
            String text;
            try {
                text = execute(o, guild, member, event.getUser());
            } catch (RuntimeException e) {
                ctx.warn.accept("A money action from Discord failed: " + e);
                text = "Something went wrong. Check `/money history` before you try again.";
            }
            Interactions.reply(event, text);
        });
    }

    private String execute(Order o, Guild guild, Member member, User user) {
        if (!ctx.running("economy")) return "The economy was switched off. Nothing was changed.";
        String problem = problem(o, member, user);
        if (problem != null) return problem + " Nothing was changed.";
        EconomyStore.Result result;
        boolean pay = o.action().equals("pay");
        if (pay) {
            synchronized (payLock) {
                String limit = overLimit(o);
                if (limit != null) return limit;
                result = ctx.game.economy().payNow(o.from().uuid(), o.to().uuid(), o.cents(), NOTE);
                if (result.ok()) payments.add(user.getId(), o.from().uuid(), o.to().uuid(), o.cents(), CrossContext.now());
            }
        } else {
            result = ctx.game.economy().adjustNow(o.to().uuid(), o.action().equals("give"), o.cents(), ctx.actorName(user));
        }
        switch (result.status()) {
            case OK -> { }
            case INSUFFICIENT_FUNDS -> {
                return "There isn't enough money. Nothing was changed.";
            }
            case RECEIVER_FULL -> {
                return o.to().name() + " can't hold that much money. Nothing was changed.";
            }
            default -> {
                return pay ? "The payment was refused. Nothing was changed." : "There was nothing to change.";
            }
        }
        ctx.audit(guild, user, "money." + o.action(), o.to().name(), money(o.cents()));
        if (pay) {
            Tasks.sync(ctx.plugin, () -> {
                Player target = Bukkit.getPlayer(o.to().uuid());
                if (target != null) Msg.ok(target, o.from().name() + " paid you " + money(o.cents()) + " from Discord.");
            });
            return "Paid " + bold(o.to().name()) + " " + money(o.cents()) + ". You now have " + money(result.fromAfter()) + ".";
        }
        return bold(o.to().name()) + " now has " + money(balanceOf(o.to())) + ".";
    }
}
