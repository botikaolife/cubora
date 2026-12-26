package com.mcserver.discordbot.cross;

import com.mcserver.discordbot.admin.ServerBridge;
import com.mcserver.discordbot.admin.Tier;
import com.mcserver.discordbot.commands.SlashCapable;
import com.mcserver.discordbot.cross.SettingVoteStore.Count;
import com.mcserver.discordbot.cross.SettingVoteStore.Status;
import com.mcserver.discordbot.cross.SettingVoteStore.Vote;
import com.mcserver.discordbot.game.mainrules.MainRulesModule;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.worlds.WorldsModule;
import com.mcserver.discordbot.guild.Interactions;
import com.mcserver.discordbot.settings.ModuleManager;
import com.mcserver.discordbot.util.EmbedUtil;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.buttons.Button;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent;
import net.dv8tion.jda.api.interactions.commands.OptionMapping;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.build.CommandData;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import net.dv8tion.jda.api.interactions.commands.build.OptionData;
import net.dv8tion.jda.api.interactions.commands.build.SubcommandData;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.Locale;

/**
 * {@code /settingvote}: staff ask the members about one setting of the Minecraft server, such as keep inventory, and
 * the answer is carried out, at once or after staff confirm it. Starting, ending and confirming take the admin tier,
 * checked again on every click.
 */
public final class SettingVoteCommand implements CrossCommand, SlashCapable, Interactions.Handler {

    public static final String KEY = "svote";
    private static final long USUAL_MINUTES = 24 * 60;

    /** What can be voted on. The names are stored. */
    enum Topic {
        KEEP_INVENTORY("Keep inventory", "Keep items and XP on death?", "Drop items on death?"),
        NETHER("The Nether", "Open the Nether?", "Close the Nether?"),
        END("The End", "Open the End?", "Close the End?"),
        PVP("PvP", "Let players hurt each other?", "Stop players from hurting each other?"),
        UNLOCKS("Gear unlocks by day", "Unlock better gear day by day?", "Allow all gear from the start?");

        final String label;
        final String on;
        final String off;

        Topic(String label, String on, String off) {
            this.label = label;
            this.on = on;
            this.off = off;
        }

        String question(boolean wanted) {
            return wanted ? on : off;
        }

        MainRulesModule.Rule rule() {
            return MainRulesModule.Rule.find(name().toLowerCase(Locale.ROOT).replace('_', '-'));
        }

        static Topic find(String name) {
            for (Topic t : values()) if (t.name().equalsIgnoreCase(name)) return t;
            return null;
        }
    }

    private final CrossContext ctx;
    private final SettingVoteStore store;

    public SettingVoteCommand(CrossContext ctx, SettingVoteStore store) {
        this.ctx = ctx;
        this.store = store;
    }

    @Override public String getName() { return "settingvote"; }
    @Override public String getDescription() { return "Staff: let members vote on a server setting, such as keep inventory"; }
    @Override public String getUsage() { return "/settingvote <start|end|cancel|list>"; }
    @Override public String getExample() { return "/settingvote start setting:Keep inventory minutes:60"; }

    @Override
    public CommandData getSlashData() {
        OptionData setting = new OptionData(OptionType.STRING, "setting", "What the vote is about", true);
        for (Topic t : Topic.values()) setting.addChoice(t.label, t.name());
        OptionData id = new OptionData(OptionType.INTEGER, "vote", "The number under the vote", true).setRequiredRange(1, 999_999_999);
        return Commands.slash("settingvote", getDescription()).addSubcommands(
                new SubcommandData("start", "Post a vote in this channel").addOptions(setting,
                        new OptionData(OptionType.STRING, "change", "What a yes does (default: the opposite of now)", false).addChoice("Turn on or open", "on").addChoice("Turn off or close", "off"),
                        new OptionData(OptionType.INTEGER, "minutes", "How long members can vote (default: one day)", false).setRequiredRange(1, 60 * 24 * 14),
                        new OptionData(OptionType.STRING, "world", "Only one world, by its id from /worlds (default: the whole server)", false).setMaxLength(24),
                        new OptionData(OptionType.BOOLEAN, "confirm", "Staff press a button before the result counts (default: no)", false)),
                new SubcommandData("end", "Count now instead of waiting").addOptions(id),
                new SubcommandData("cancel", "Call a vote off; nothing changes").addOptions(id),
                new SubcommandData("list", "Votes that are open or wait for staff"));
    }

    // ---- staff

    @Override
    public void executeSlash(SlashCommandInteractionEvent event) {
        Guild guild = ctx.guildOf(event, CrossModules.SETTINGVOTES);
        if (guild == null || !admin(event.getMember(), event)) return;
        String sub = event.getSubcommandName() == null ? "list" : event.getSubcommandName();
        long id = event.getOption("vote", 0L, OptionMapping::getAsLong);
        ctx.answer(event, () -> CrossContext.Reply.of(switch (sub) {
            case "start" -> begin(event, guild);
            case "end" -> {
                Vote v = store.find(guild.getId(), id);
                if (v == null || v.status() != Status.OPEN) yield "There is no open vote with that number.";
                ctx.audit(guild, event.getUser(), "settingvote.end", "#" + id, v.topic());
                finish(guild, v);
                yield "Counted.";
            }
            case "cancel" -> drop(guild, event.getUser(), id);
            default -> list(guild);
        }));
    }

    private boolean admin(Member member, net.dv8tion.jda.api.interactions.callbacks.IReplyCallback event) {
        if (ctx.tier(member).atLeast(Tier.ADMIN)) return true;
        Interactions.reply(event, CrossContext.needs(Tier.ADMIN));
        return false;
    }

    private String begin(SlashCommandInteractionEvent event, Guild guild) {
        Topic topic = Topic.find(event.getOption("setting", "", OptionMapping::getAsString));
        if (topic == null) return "Please pick a setting.";
        if (!(event.getChannel() instanceof TextChannel channel)) return "Use this in a normal text channel.";
        if (!channel.canTalk()) return "I can't write in this channel.";
        String world = event.getOption("world", "", OptionMapping::getAsString).trim().toLowerCase(Locale.ROOT);
        String change = event.getOption("change", OptionMapping::getAsString);
        String problem = world.isEmpty() ? null : ctx.bridge.callSyncBlocking(() -> misfit(topic, world));
        if (problem != null) return problem;
        boolean on = change != null ? change.equals("on") : !ctx.bridge.callSyncBlocking(() -> now(topic, world));
        long ends = CrossContext.now() + event.getOption("minutes", USUAL_MINUTES, OptionMapping::getAsLong) * 60;
        boolean auto = !event.getOption("confirm", false, OptionMapping::getAsBoolean);
        Vote draft = new Vote(0, guild.getId(), channel.getId(), "", topic.name(), world, on, auto, ends, Status.OPEN, event.getUser().getId());
        long id = store.create(draft);
        if (id < 0) return "There is a vote about this already. `/settingvote list` shows it.";
        Vote v = store.find(guild.getId(), id);
        try {
            Message m = channel.sendMessageEmbeds(embed(v, new Count(0, 0), null)).setComponents(buttons(v)).setAllowedMentions(List.<Message.MentionType>of()).complete();
            store.message(id, m.getId());
        } catch (RuntimeException e) {
            store.move(id, Status.OPEN, Status.DONE);
            return "I couldn't post the vote here. I need to send messages and embed links.";
        }
        ctx.audit(guild, event.getUser(), "settingvote.start", topic.name(), (on ? "on" : "off") + (world.isEmpty() ? "" : " in " + world));
        tellPlayers(world, "There is a vote on Discord: " + topic.question(on));
        return "The vote is open until <t:" + ends + ":f>." + (auto ? " The result counts at once." : " You confirm the result.");
    }

    private String list(Guild guild) {
        StringBuilder sb = new StringBuilder();
        for (Vote v : store.open(guild.getId())) {
            Count c = store.count(v.id());
            sb.append("`#").append(v.id()).append("` ").append(question(v)).append(" ").append(c.yes()).append(" yes, ").append(c.no()).append(" no, ")
                    .append(v.status() == Status.OPEN ? "ends <t:" + v.endsAt() + ":R>" : "waits for staff").append('\n');
        }
        return sb.isEmpty() ? "No vote is open." : sb.toString();
    }

    private String drop(Guild guild, User user, long id) {
        Vote v = store.find(guild.getId(), id);
        if (v == null || !store.move(id, Status.OPEN, Status.DONE) && !store.move(id, Status.WAITING, Status.DONE)) return "There is no open vote with that number.";
        ctx.audit(guild, user, "settingvote.cancel", "#" + id, v.topic());
        edit(guild, v, "Called off by staff. Nothing changes.", List.of());
        return "Called off. Nothing changes.";
    }

    // ---- buttons

    @Override
    public void button(ButtonInteractionEvent event, String[] args) {
        if (args.length < 2 || !args[1].matches("\\d{1,9}")) return;
        Guild guild = ctx.guildOf(event, CrossModules.SETTINGVOTES);
        if (guild == null) return;
        long id = Long.parseLong(args[1]);
        switch (args[0]) {
            case "yes", "no" -> ctx.answer(event, () -> CrossContext.Reply.of(vote(guild, event.getUser().getId(), id, args[0].equals("yes"))));
            case "apply" -> {
                if (!admin(event.getMember(), event)) return;
                ctx.answer(event, () -> {
                    Vote v = store.find(guild.getId(), id);
                    if (v == null || !store.move(id, Status.WAITING, Status.DONE)) return CrossContext.Reply.of("This vote is settled already.");
                    String said = carryOut(guild, v, ctx.actorName(event.getUser()));
                    ctx.audit(guild, event.getUser(), "settingvote.confirm", "#" + id, v.topic());
                    return CrossContext.Reply.of(said);
                });
            }
            case "drop" -> {
                if (admin(event.getMember(), event)) ctx.answer(event, () -> CrossContext.Reply.of(drop(guild, event.getUser(), id)));
            }
            default -> Interactions.reply(event, "This button no longer does anything.");
        }
    }

    private String vote(Guild guild, String discordId, long id, boolean yes) {
        Vote v = store.find(guild.getId(), id);
        if (v == null) return "This vote is over.";
        if (ctx.setting("settingvotes.linked-only") && ctx.byDiscord(discordId) == null) return "Only players can vote here. Use `/link` to connect your Minecraft account.";
        if (!store.answer(id, discordId, yes, CrossContext.now())) return "This vote is over.";
        edit(guild, v, null, buttons(v));
        return "You voted " + (yes ? "yes" : "no") + ". You can change it until the vote ends.";
    }

    // ---- the end of a vote

    /** Timer task. */
    public void tick() {
        JDA jda = ctx.connected();
        if (jda == null) return;
        for (Vote v : store.due(CrossContext.now())) {
            Guild guild = jda.getGuildById(v.guildId());
            if (guild != null && ctx.modules.isOn(guild.getId(), CrossModules.SETTINGVOTES)) finish(guild, v);
        }
    }

    private void finish(Guild guild, Vote v) {
        Count c = store.count(v.id());
        boolean passed = c.passed(ctx.game.settings().getInt("settingvotes.min-votes"));
        if (!store.move(v.id(), Status.OPEN, passed && !v.auto() ? Status.WAITING : Status.DONE)) return;
        String tally = c.yes() + " yes, " + c.no() + " no";
        if (!passed) {
            String why = c.yes() > c.no() ? "Too few votes. Nothing changes." : "No majority for it. Nothing changes.";
            edit(guild, v, why, List.of());
            tellPlayers(v.world(), "The vote on Discord is over (" + tally + "). Nothing changes: " + Topic.find(v.topic()).label);
            return;
        }
        if (v.auto()) carryOut(guild, v, "discord-vote");
        else edit(guild, v, "The members said yes. Staff decide now.", List.of(ActionRow.of(
                Button.success(Interactions.id(KEY, "apply", v.id()), "Do it (staff)"), Button.secondary(Interactions.id(KEY, "drop", v.id()), "Leave it (staff)"))));
    }

    /** The vote is DONE already. When Minecraft does not take it, it waits for staff again. */
    private String carryOut(Guild guild, Vote v, String actor) {
        Topic topic = Topic.find(v.topic());
        ModuleManager.Result done;
        try {
            done = ctx.bridge.callSyncBlocking(() -> apply(topic, v.world(), v.on(), actor));
        } catch (ServerBridge.ServerCallException e) {
            done = new ModuleManager.Result(false, "The Minecraft server didn't answer in time.");
        }
        if (!done.ok()) {
            store.move(v.id(), Status.DONE, Status.WAITING);
            edit(guild, v, "The members said yes, but it did not work: " + done.message(), List.of(ActionRow.of(
                    Button.success(Interactions.id(KEY, "apply", v.id()), "Try again (staff)"), Button.secondary(Interactions.id(KEY, "drop", v.id()), "Leave it (staff)"))));
            return "That did not work: " + done.message();
        }
        ctx.auditSync(guild, "settingvote.apply", topic.name() + (v.world().isEmpty() ? "" : " in " + v.world()), v.on() ? "on" : "off");
        Count c = store.count(v.id());
        edit(guild, v, "The members said yes, and it is done.", List.of());
        tellPlayers(v.world(), "The vote on Discord decided this (" + c.yes() + " yes, " + c.no() + " no): " + topic.label);
        return "Done: " + done.message();
    }

    // ---- Minecraft, on its main thread

    private String misfit(Topic topic, String world) {
        if (topic == Topic.UNLOCKS) return "This setting counts for the whole server. Leave the world out.";
        List<WorldsModule.View> views = ctx.game.worlds().views();
        if (views.isEmpty()) return "Your server has only one world. Leave the world out.";
        String rule = topic.name().toLowerCase(Locale.ROOT).replace('_', '-');
        for (WorldsModule.View w : views) {
            if (w.id().equals(world)) return w.rules().stream().anyMatch(r -> r.id().equals(rule)) ? null : topic.label + " can't be changed in " + w.name() + ".";
        }
        return "There is no such world. These are: " + String.join(", ", views.stream().map(WorldsModule.View::id).toList()) + ".";
    }

    private boolean now(Topic topic, String world) {
        if (topic == Topic.UNLOCKS) return ctx.running("unlocks");
        if (topic != Topic.PVP) return ctx.game.mainRules().is(world.isEmpty() ? null : world, topic.rule());
        for (WorldsModule.View w : ctx.game.worlds().views()) {
            if (w.id().equals(world)) return w.rules().stream().anyMatch(r -> r.id().equals("pvp") && r.value().equals("on"));
        }
        return Bukkit.getWorlds().get(0).getPVP();
    }

    private ModuleManager.Result apply(Topic topic, String world, boolean on, String actor) {
        if (topic == Topic.UNLOCKS) return ctx.manager.setEnabled("unlocks", on, actor);
        if (topic != Topic.PVP) return ctx.game.mainRules().set(world.isEmpty() ? null : world, topic.rule(), on, actor);
        String value = on ? "on" : "off";
        if (!world.isEmpty()) return ctx.game.worlds().change(world, "pvp", value, actor);
        List<WorldsModule.View> views = ctx.game.worlds().views();
        // Hunters without PvP could not hunt.
        for (WorldsModule.View w : views) if (!ctx.game.worlds().isManhunt(w.id())) ctx.game.worlds().change(w.id(), "pvp", value, actor);
        if (views.isEmpty()) for (World w : Bukkit.getWorlds()) w.setPVP(on);
        return new ModuleManager.Result(true, on ? "Players can hurt each other." : "Players can't hurt each other.");
    }

    private void tellPlayers(String world, String text) {
        try {
            ctx.bridge.callSyncBlocking(() -> {
                for (Player p : Bukkit.getOnlinePlayers()) if (world.isEmpty() || ctx.game.worlds().at(p).equals(world)) Msg.info(p, text);
                return true;
            });
        } catch (ServerBridge.ServerCallException e) {
            ctx.warn.accept("Players were not told about a vote: " + e.getMessage());
        }
    }

    // ---- the message

    private static String question(Vote v) {
        return "**" + Topic.find(v.topic()).question(v.on()) + "**" + (v.world().isEmpty() ? "" : " (world `" + v.world() + "`)");
    }

    private static List<ActionRow> buttons(Vote v) {
        return List.of(ActionRow.of(Button.success(Interactions.id(KEY, "yes", v.id()), "Yes"), Button.danger(Interactions.id(KEY, "no", v.id()), "No")));
    }

    /** @param result null while the vote is open */
    private static MessageEmbed embed(Vote v, Count c, String result) {
        return EmbedUtil.base().setTitle("🗳️ Vote on the Minecraft server")
                .setDescription(question(v) + "\n\n✅ " + c.yes() + "   ❌ " + c.no() + "\n\n"
                        + (result != null ? result : "Ends <t:" + v.endsAt() + ":R>. " + (v.auto() ? "The result counts at once." : "Staff confirm the result.")))
                .setFooter("Vote #" + v.id()).build();
    }

    private void edit(Guild guild, Vote v, String result, List<ActionRow> rows) {
        TextChannel channel = guild.getTextChannelById(v.channelId());
        Vote now = store.find(guild.getId(), v.id());
        if (channel == null || now == null || now.messageId().isEmpty()) return;
        if (result == null && now.status() != Status.OPEN) return; // ended while this answer was counted
        channel.editMessageEmbedsById(now.messageId(), embed(v, store.count(v.id()), result)).setComponents(rows).queue(ok -> { }, err -> { });
    }
}
