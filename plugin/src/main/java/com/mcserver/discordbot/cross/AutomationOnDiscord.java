package com.mcserver.discordbot.cross;

import com.mcserver.discordbot.admin.Tier;
import com.mcserver.discordbot.bridge.BridgeFormat;
import com.mcserver.discordbot.commands.AutoCompletes;
import com.mcserver.discordbot.commands.SlashCapable;
import com.mcserver.discordbot.game.custom.AutoStore;
import com.mcserver.discordbot.game.custom.AutomationModule;
import com.mcserver.discordbot.game.custom.Rule;
import com.mcserver.discordbot.game.custom.ScriptRunner;
import com.mcserver.discordbot.game.custom.Step;
import com.mcserver.discordbot.game.custom.Template;
import com.mcserver.discordbot.guild.Interactions;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.channel.ChannelType;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.events.interaction.command.CommandAutoCompleteInteractionEvent;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.events.message.MessageReceivedEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import net.dv8tion.jda.api.interactions.commands.OptionMapping;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.build.CommandData;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import net.dv8tion.jda.api.interactions.commands.build.OptionData;
import net.dv8tion.jda.api.interactions.commands.build.SubcommandData;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Automations on Discord: where the steps {@code discord} and {@code alert} post, a warning when a rule fails, {@code
 * /automation} for admins, and answers to custom commands like {@code !website}. Rules are made in Minecraft.
 */
public final class AutomationOnDiscord extends ListenerAdapter implements CrossCommand, SlashCapable, AutoCompletes, ScriptRunner.DiscordOut {

    private static final String POSTS = "autocast.posts";
    private static final String ALERTS = "autocast.alerts";
    private static final String OWNER_ONLY = "It runs commands, so only the owner can start it from Discord.";
    private static final String MINECRAFT_MODULE = "automation";
    /** After a server start the bot needs a moment; a post waits this long for it. */
    private static final int CONNECT_TRIES = 12;
    private static final long CONNECT_WAIT = 5;
    private static final long ANSWER_MILLIS = 3000;

    private final CrossContext ctx;
    private final String prefix;
    /** Names of the bot's own commands that answer to the prefix; those win. */
    private final Predicate<String> builtIn;
    /** Last answer per channel and command, so nobody can flood a channel with it. */
    private final Map<String, Long> answered = new ConcurrentHashMap<>();

    AutomationOnDiscord(CrossContext ctx, String prefix, Predicate<String> builtIn) {
        this.ctx = ctx;
        this.prefix = prefix;
        this.builtIn = builtIn;
    }

    private AutomationModule module() {
        return ctx.game.custom().automation;
    }

    // ---- posting

    @Override
    public void send(String text, boolean staff, Consumer<String> done) {
        ctx.run(() -> send(text, staff, done, 0)); // reading the channel is database work
    }

    private void send(String text, boolean staff, Consumer<String> done, int tries) {
        JDA jda = ctx.connected();
        if (jda == null) {
            if (tries >= CONNECT_TRIES || !ctx.running(CrossModules.AUTOCAST)) done.accept("the bot is not connected to Discord");
            else ctx.tasks.later(CONNECT_WAIT, () -> send(text, staff, done, tries + 1));
            return;
        }
        List<TextChannel> channels = new ArrayList<>();
        String problem = null;
        for (Guild guild : jda.getGuilds()) {
            String id = ctx.config.id(guild.getId(), staff ? ALERTS : POSTS);
            if (id.isEmpty() || !ctx.modules.isOn(guild.getId(), CrossModules.AUTOCAST)) continue;
            TextChannel channel = guild.getTextChannelById(id);
            String no = problem(channel, staff);
            if (no == null) channels.add(channel);
            else problem = no;
        }
        if (channels.isEmpty()) {
            done.accept(problem != null ? "the Discord channel can't be used: " + problem : "no Discord channel is chosen (/automation setup on Discord)");
            return;
        }
        AtomicInteger open = new AtomicInteger(channels.size());
        AtomicInteger sent = new AtomicInteger();
        for (TextChannel channel : channels) {
            Runnable end = () -> {
                // Good when it arrived somewhere: trying again would post it twice there.
                if (open.decrementAndGet() == 0) done.accept(sent.get() > 0 ? null : "Discord did not take the message");
            };
            try {
                channel.sendMessage(CrossContext.clip(text, 1900)).setAllowedMentions(List.<Message.MentionType>of()).queue(ok -> {
                    sent.incrementAndGet();
                    end.run();
                }, err -> end.run());
            } catch (RuntimeException e) {
                end.run(); // a permission was taken away just now
            }
        }
    }

    private static String problem(TextChannel channel, boolean staff) {
        if (channel == null) return "that text channel doesn't exist";
        if (!channel.canTalk()) return "I can't write there";
        return staff && channel.getGuild().getPublicRole().hasPermission(channel, Permission.VIEW_CHANNEL) ? "everyone can read it and alerts are for staff" : null;
    }

    /** A rule failed. Quiet when no alert channel was chosen: staff in the game were told too. */
    void alert(AutomationModule.Alert a) {
        if (ctx.running(CrossModules.AUTOCAST)) ctx.run(() -> send("⚠️ Automation **" + a.rule() + "** " + BridgeFormat.escapeMarkdown(a.text()) + ".", true, error -> { }, CONNECT_TRIES));
    }

    // ---- custom answers

    @Override
    public void onMessageReceived(MessageReceivedEvent event) {
        if (!event.isFromGuild() || event.getAuthor().isBot() || event.isWebhookMessage()) return;
        String text = event.getMessage().getContentRaw();
        if (!text.startsWith(prefix) || !ctx.running("customcommands") || !ctx.setting("autocast.answers") || !ctx.modules.isOn(event.getGuild().getId(), CrossModules.AUTOCAST)) return;
        String name = text.substring(prefix.length()).strip().split("\\s+", 2)[0].toLowerCase(Locale.ROOT);
        String answer = name.isEmpty() || builtIn.test(name) ? null : ctx.game.custom().commands.answer(name);
        if (answer == null) return;
        long now = System.currentTimeMillis();
        String key = event.getChannel().getId() + " " + name;
        Long last = answered.get(key);
        if (last != null && now - last < ANSWER_MILLIS) return;
        if (answered.size() > 1000) answered.clear();
        answered.put(key, now);
        ctx.run(() -> {
            Map<String, String> values = Template.names(answer).isEmpty() ? Map.of() : ctx.bridge.callSyncBlocking(() -> ctx.game.custom().commands.general());
            try {
                event.getChannel().sendMessage(CrossContext.clip(Template.discord(answer, values), 1950)).setAllowedMentions(List.<Message.MentionType>of()).queue(ok -> { }, err -> { });
            } catch (RuntimeException e) {
                // No permission to write here.
            }
        });
    }

    // ---- /automation

    @Override public String getName() { return "automation"; }
    @Override public String getDescription() { return "See, run and pause the Minecraft server's automations (admins)"; }
    @Override public String getUsage() { return "/automation <list|history|run|pause|resume|setup|off>"; }
    @Override public String getExample() { return "/automation run rule:weekend-bonus"; }

    @Override
    public CommandData getSlashData() {
        OptionData rule = new OptionData(OptionType.STRING, "rule", "The name from /automation list", true, true).setMaxLength(32);
        OptionData kind = new OptionData(OptionType.STRING, "for", "What is posted there", true).addChoice("posts for everyone", "posts").addChoice("alerts for staff", "alerts");
        return Commands.slash("automation", getDescription()).addSubcommands(
                new SubcommandData("list", "Show the rules and when they run next"),
                new SubcommandData("history", "Show the latest runs and what went wrong").addOptions(
                        new OptionData(OptionType.STRING, "rule", "Only this rule", false, true).setMaxLength(32)),
                new SubcommandData("run", "Run a rule now").addOptions(rule).addOptions(
                        new OptionData(OptionType.STRING, "player", "Who it is about, if it is about a player who is online", false).setMaxLength(32)),
                new SubcommandData("pause", "Stop a rule for now").addOptions(rule),
                new SubcommandData("resume", "Start a paused rule again").addOptions(rule),
                new SubcommandData("setup", "Choose where automations post").addOptions(kind,
                        new OptionData(OptionType.CHANNEL, "channel", "Where to post", true).setChannelTypes(ChannelType.TEXT)),
                new SubcommandData("off", "Stop posting there").addOptions(kind));
    }

    @Override
    public void complete(CommandAutoCompleteInteractionEvent event) {
        if (!event.getFocusedOption().getName().equals("rule")) return;
        // Rule names are for admins, like the command.
        boolean may = event.getGuild() != null && ctx.running(MINECRAFT_MODULE) && ctx.tier(event.getMember()).atLeast(Tier.ADMIN);
        String typed = event.getFocusedOption().getValue().toLowerCase(Locale.ROOT);
        event.replyChoiceStrings(may ? module().rules().all().keySet().stream().filter(r -> r.contains(typed)).limit(25).toList() : List.of()).queue(ok -> { }, err -> { });
    }

    @Override
    public void executeSlash(SlashCommandInteractionEvent event) {
        Guild guild = ctx.guildOf(event, CrossModules.AUTOCAST);
        if (guild == null) return;
        if (!ctx.tier(event.getMember()).atLeast(Tier.ADMIN)) {
            Interactions.reply(event, CrossContext.needs(Tier.ADMIN));
            return;
        }
        String sub = event.getSubcommandName() == null ? "list" : event.getSubcommandName();
        String rule = event.getOption("rule", "", OptionMapping::getAsString).strip().toLowerCase(Locale.ROOT);
        Tier tier = ctx.tier(event.getMember());
        switch (sub) {
            case "setup", "off" -> channel(event, guild, sub.equals("setup"));
            case "history" -> answer(event, () -> history(rule));
            case "run" -> {
                String player = event.getOption("player", "", OptionMapping::getAsString).strip();
                String by = ctx.actorName(event.getUser());
                answer(event, () -> ctx.bridge.callSyncBlocking(() -> {
                    Rule r = module().rules().get(rule);
                    if (r == null) return "There is no rule called " + plain(rule) + ".";
                    if (!mayStart(r, tier)) return OWNER_ONLY;
                    Player p = player.isEmpty() ? null : Bukkit.getPlayerExact(player);
                    String no = module().runNow(r, p, by);
                    if (no != null) return "It did not run: " + plain(no) + ".";
                    ctx.audit(guild, event.getUser(), "automation.run", rule, player);
                    return "Started **" + rule + "**. `/automation history` shows how it went.";
                }));
            }
            case "pause", "resume" -> {
                String by = ctx.actorName(event.getUser());
                answer(event, () -> ctx.bridge.callSyncBlocking(() -> {
                    Rule r = module().rules().get(rule);
                    if (r == null) return "There is no rule called " + plain(rule) + ".";
                    if (sub.equals("resume") && !r.enabled()) return "It is switched off in its file. Start it in Minecraft with `/automation resume " + rule + "`.";
                    if (sub.equals("resume") && !mayStart(r, tier)) return OWNER_ONLY;
                    if (sub.equals("resume")) module().resume(rule);
                    else module().pause(rule, "paused by " + by);
                    ctx.audit(guild, event.getUser(), "automation." + sub, rule, "");
                    return "**" + rule + "** is " + (sub.equals("resume") ? "on again." : "paused.");
                }));
            }
            default -> answer(event, () -> ctx.bridge.callSyncBlocking(this::list));
        }
    }

    /** In Minecraft starting a rule that runs commands needs a permission of its own; here it takes the owner. */
    static boolean mayStart(Rule r, Tier tier) {
        return !Step.runsCommands(r.steps()) || tier.atLeast(Tier.OWNER);
    }

    private void answer(SlashCommandInteractionEvent event, Supplier<String> work) {
        ctx.answer(event, () -> CrossContext.Reply.of(ctx.running(MINECRAFT_MODULE) ? work.get() : "Automations are switched off on the Minecraft server."));
    }

    private static String plain(String text) {
        return BridgeFormat.escapeMarkdown(BridgeFormat.stripLegacyCodes(text));
    }

    private String list() {
        StringBuilder sb = new StringBuilder();
        for (Rule r : module().rules().all().values()) {
            String paused = module().paused(r);
            long next = module().nextAt(r);
            sb.append(paused.isEmpty() ? "🟢 **" : "⏸️ **").append(r.id()).append("** ").append(plain(r.trigger().raw()));
            if (!paused.isEmpty()) sb.append(" (").append(plain(paused)).append(')');
            else if (next > 0) sb.append(", next <t:").append(next).append(":R>");
            sb.append('\n');
        }
        return sb.isEmpty() ? "There are no rules yet. Make them in Minecraft with `/automation`." : sb.toString();
    }

    private String history(String rule) {
        List<AutoStore.Run> runs = module().store().history(rule.isEmpty() ? null : "rule:" + rule, 15);
        StringBuilder sb = new StringBuilder();
        for (AutoStore.Run r : runs) {
            sb.append(r.result().equals("DONE") ? "✅" : r.result().equals("FAILED") ? "❌" : "➖").append(" <t:").append(r.at()).append(":f> **")
                    .append(plain(r.source().substring(r.source().indexOf(':') + 1))).append("** ").append(plain(r.detail()))
                    .append(r.player().isEmpty() ? "" : " (" + plain(r.player()) + ")").append('\n');
        }
        return sb.isEmpty() ? "Nothing has run yet." : sb.toString();
    }

    private void channel(SlashCommandInteractionEvent event, Guild guild, boolean on) {
        boolean staff = event.getOption("for", "posts", OptionMapping::getAsString).equals("alerts");
        String key = staff ? ALERTS : POSTS;
        String what = staff ? "Alerts from automations" : "Posts from automations";
        if (!on) {
            ctx.config.set(guild.getId(), key, "");
            ctx.audit(guild, event.getUser(), "autocast.off", staff ? "alerts" : "posts", "");
            Interactions.reply(event, what + " are no longer sent here.");
            return;
        }
        TextChannel channel = event.getOption("channel", OptionMapping::getAsChannel) instanceof TextChannel t ? t : null;
        String problem = problem(channel, staff);
        if (problem != null) {
            Interactions.reply(event, "Can't post there: " + problem + ".");
            return;
        }
        ctx.config.set(guild.getId(), key, channel.getId());
        ctx.audit(guild, event.getUser(), "autocast.setup", "#" + channel.getName(), staff ? "alerts" : "posts");
        Interactions.reply(event, what + " go to " + channel.getAsMention() + "." + (ctx.running(MINECRAFT_MODULE) ? "" : " Automations are still switched off in Minecraft: `/settings set automation.enabled on`."));
    }
}
