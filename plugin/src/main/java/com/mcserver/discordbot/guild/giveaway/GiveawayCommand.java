package com.mcserver.discordbot.guild.giveaway;

import net.dv8tion.jda.api.components.actionrow.ActionRow;
import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.commands.CommandContext;
import com.mcserver.discordbot.commands.SlashCapable;
import com.mcserver.discordbot.guild.DiscordAudit;
import com.mcserver.discordbot.guild.GuildConfig;
import com.mcserver.discordbot.guild.GuildModules;
import com.mcserver.discordbot.guild.Interactions;
import com.mcserver.discordbot.guild.Staff;
import com.mcserver.discordbot.linking.LinkStore;
import com.mcserver.discordbot.util.EmbedUtil;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.Role;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.entities.channel.middleman.GuildChannel;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent;
import net.dv8tion.jda.api.interactions.commands.OptionMapping;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.build.CommandData;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import net.dv8tion.jda.api.interactions.commands.build.OptionData;
import net.dv8tion.jda.api.interactions.commands.build.SubcommandData;
import net.dv8tion.jda.api.components.buttons.Button;

import java.security.SecureRandom;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * Giveaways. Staff start one with a prize, a duration, a number of winners and optional entry rules (a role, a
 * linked Minecraft account). Members press Enter (again to leave). When the time is up the timer task picks the
 * winners fairly and announces them; staff can end early, reroll or cancel. Everything survives a restart because
 * it lives in the database, and every staff action is audited.
 */
public class GiveawayCommand implements BotCommand, SlashCapable, Interactions.Handler {

    public static final String MODULE = "giveaways";
    public static final String KEY = "giveaway";

    private final GiveawayStore store;
    private final GuildConfig config;
    private final GuildModules modules;
    private final LinkStore links;
    private final DiscordAudit audit;
    private final Supplier<JDA> jda;
    private final SecureRandom random = new SecureRandom();

    public GiveawayCommand(GiveawayStore store, GuildConfig config, GuildModules modules, LinkStore links, DiscordAudit audit, Supplier<JDA> jda) {
        this.store = store;
        this.config = config;
        this.modules = modules;
        this.links = links;
        this.audit = audit;
        this.jda = jda;
    }

    @Override public String getName() { return "giveaway"; }
    @Override public String getDescription() { return "Give something away: members press Enter, the bot draws the winner"; }
    @Override public String getUsage() { return "/giveaway <start|help|list|end|reroll|cancel>"; }
    @Override public String getExample() { return "/giveaway start prize:Diamond kit time:1 day"; }
    @Override public String getCategory() { return "Community"; }

    @Override
    public void execute(CommandContext event, String[] args) {
        event.replyPrivate("Please use the slash command: " + getUsage());
    }

    @Override
    public CommandData getSlashData() {
        OptionData id = new OptionData(OptionType.INTEGER, "id", "Only needed when there are several: the number from /giveaway list", false).setMinValue(1);
        OptionData time = new OptionData(OptionType.STRING, "time", "How long people can enter", true);
        TIMES.forEach((label, value) -> time.addChoice(label, value));
        return Commands.slash("giveaway", "Give something away: members press Enter, the bot draws the winner").addSubcommands(
                new SubcommandData("start", "Start a giveaway, for example: prize Diamond kit, time 1 day").addOptions(
                        new OptionData(OptionType.STRING, "prize", "What you give away", true).setMaxLength(200),
                        time,
                        new OptionData(OptionType.INTEGER, "winners", "How many people win (1 if left out)", false).setRequiredRange(1, GiveawayRules.MAX_WINNERS),
                        new OptionData(OptionType.CHANNEL, "channel", "Where to post it (this channel if left out)", false),
                        new OptionData(OptionType.ROLE, "only_role", "Only people with this role can enter", false),
                        new OptionData(OptionType.BOOLEAN, "linked_only", "Only people who connected their Minecraft account", false)),
                new SubcommandData("help", "How giveaways work, with an example"),
                new SubcommandData("list", "The giveaways that are running"),
                new SubcommandData("end", "Draw the winner now instead of waiting").addOptions(id),
                new SubcommandData("reroll", "The winner did not answer: draw another one").addOptions(id,
                        new OptionData(OptionType.INTEGER, "winners", "How many new winners (as many as before if left out)", false)
                                .setRequiredRange(1, GiveawayRules.MAX_WINNERS)),
                new SubcommandData("cancel", "Stop a giveaway without a winner").addOptions(id));
    }

    private static final java.util.Map<String, String> TIMES = times();

    private static java.util.Map<String, String> times() {
        java.util.Map<String, String> out = new java.util.LinkedHashMap<>();
        out.put("10 minutes", "10m");
        out.put("1 hour", "1h");
        out.put("6 hours", "6h");
        out.put("1 day", "1d");
        out.put("3 days", "3d");
        out.put("1 week", "7d");
        out.put("2 weeks", "14d");
        return out;
    }

    static final String HELP = """
            **A giveaway in three steps**
            1. `/giveaway start prize:Diamond kit time:1 day`
            2. Members press **Enter** under the message.
            3. When the time is up the bot draws the winner and tags them. You hand over the prize.

            `/giveaway list` shows what runs. `/giveaway end` draws now, `/giveaway reroll` draws someone else, `/giveaway cancel` stops it.""";

    @Override
    public void executeSlash(SlashCommandInteractionEvent event) {
        Guild guild = event.getGuild();
        Member member = event.getMember();
        if (guild == null || !Staff.isStaff(member, config)) {
            Interactions.reply(event, "Only staff can run giveaways.");
            return;
        }
        String sub = event.getSubcommandName() == null ? "list" : event.getSubcommandName();
        if (sub.equals("start")) {
            start(event, guild, member);
            return;
        }
        if (sub.equals("help")) {
            Interactions.reply(event, HELP);
            return;
        }
        if (sub.equals("list")) {
            StringBuilder sb = new StringBuilder();
            for (GiveawayStore.Giveaway g : store.active(guild.getId())) {
                sb.append("#").append(g.id()).append(" **").append(g.prize()).append("** in <#").append(g.channelId())
                        .append(">, ends <t:").append(g.endsAt()).append(":R>, ").append(store.entryCount(g.id())).append(" entries\n");
            }
            Interactions.reply(event, sb.isEmpty() ? "No giveaways are running. Start one with `/giveaway start`." : sb.toString());
            return;
        }
        long number = event.getOption("id", 0L, OptionMapping::getAsLong);
        GiveawayStore.Giveaway g;
        if (number > 0) {
            g = store.find(guild.getId(), number);
        } else if (sub.equals("reroll")) {
            g = store.lastEnded(guild.getId());
        } else {
            List<GiveawayStore.Giveaway> running = store.active(guild.getId());
            if (running.size() > 1) {
                Interactions.reply(event, "Several giveaways are running. Add `id:` with the number from `/giveaway list`.");
                return;
            }
            g = running.isEmpty() ? null : running.get(0);
        }
        if (g == null) {
            Interactions.reply(event, number > 0 ? "There is no giveaway with that number here." : "There is no giveaway to do that with.");
            return;
        }
        switch (sub) {
            case "end" -> {
                if (!g.active()) {
                    Interactions.reply(event, "That giveaway already ended.");
                    return;
                }
                Interactions.reply(event, finish(g, member.getId()) ? "Ended giveaway #" + g.id() + "." : "That giveaway already ended.");
            }
            case "cancel" -> {
                if (!store.cancel(g.id())) {
                    Interactions.reply(event, "That giveaway isn't running.");
                    return;
                }
                audit.record(guild.getId(), member.getId(), "giveaway.cancel", "#" + g.id(), g.prize());
                editMessage(guild, g, EmbedUtil.base().setTitle("🎁 " + g.prize()).setDescription("This giveaway was cancelled."));
                Interactions.reply(event, "Cancelled giveaway #" + g.id() + ".");
            }
            case "reroll" -> {
                if (!"ENDED".equals(g.status())) {
                    Interactions.reply(event, "You can only reroll a giveaway that has ended.");
                    return;
                }
                int count = event.getOption("winners", g.winners(), OptionMapping::getAsInt);
                List<String> previous = GiveawayRules.splitIds(g.winnerIds());
                List<String> fresh = GiveawayRules.pick(eligible(guild, g), count, previous, random);
                if (fresh.isEmpty()) {
                    Interactions.reply(event, "There is nobody left to pick.");
                    return;
                }
                List<String> all = new java.util.ArrayList<>(previous);
                all.addAll(fresh);
                store.setWinners(g.id(), String.join(",", all));
                audit.record(guild.getId(), member.getId(), "giveaway.reroll", "#" + g.id(), String.join(",", fresh));
                announce(guild, g, fresh, true);
                Interactions.reply(event, "Rerolled giveaway #" + g.id() + ".");
            }
            default -> Interactions.reply(event, "Please pick a subcommand.");
        }
    }

    private void start(SlashCommandInteractionEvent event, Guild guild, Member member) {
        long seconds = GiveawayRules.parseDuration(event.getOption("time", OptionMapping::getAsString));
        String problem = GiveawayRules.durationProblem(seconds);
        if (problem != null) {
            Interactions.reply(event, problem);
            return;
        }
        GuildChannel picked = event.getOption("channel", OptionMapping::getAsChannel);
        TextChannel channel = picked instanceof TextChannel t ? t : event.getChannel() instanceof TextChannel t2 ? t2 : null;
        if (channel == null || !channel.canTalk()) {
            Interactions.reply(event, "I can't post in that channel.");
            return;
        }
        String prize = event.getOption("prize", OptionMapping::getAsString);
        int winners = event.getOption("winners", 1, OptionMapping::getAsInt);
        Role role = event.getOption("only_role", OptionMapping::getAsRole);
        boolean linked = Boolean.TRUE.equals(event.getOption("linked_only", OptionMapping::getAsBoolean));
        long endsAt = System.currentTimeMillis() / 1000 + seconds;
        long id = store.create(guild.getId(), channel.getId(), member.getId(), prize, winners, role == null ? null : role.getId(), linked, endsAt);
        GiveawayStore.Giveaway g = store.find(guild.getId(), id);
        channel.sendMessageEmbeds(card(g, 0).build())
                .setComponents(ActionRow.of(Button.success(Interactions.id(KEY, "enter", id), "🎉 Enter")))
                .queue(msg -> {
                    store.setMessage(id, msg.getId());
                    audit.record(guild.getId(), member.getId(), "giveaway.start", "#" + id, prize);
                    Interactions.reply(event, "Giveaway #" + id + " started in " + channel.getAsMention() + ".");
                }, err -> {
                    store.cancel(id);
                    Interactions.reply(event, "Couldn't post the giveaway: " + err.getMessage());
                });
    }

    private EmbedBuilder card(GiveawayStore.Giveaway g, int entries) {
        StringBuilder rules = new StringBuilder("Press **Enter** to join; press again to leave.\nEnds <t:" + g.endsAt() + ":R>.\n"
                + g.winners() + (g.winners() == 1 ? " winner" : " winners") + ", hosted by <@" + g.hostId() + ">.");
        if (g.requiredRoleId() != null) rules.append("\nOnly members with <@&").append(g.requiredRoleId()).append("> may enter.");
        if (g.linkedOnly()) rules.append("\nOnly members with a linked Minecraft account may enter.");
        return EmbedUtil.base().setTitle("🎁 " + g.prize()).setDescription(rules).setFooter("Giveaway #" + g.id() + " · " + entries + " entries");
    }

    @Override
    public void button(ButtonInteractionEvent event, String[] args) {
        Guild guild = event.getGuild();
        Member member = event.getMember();
        if (guild == null || member == null || args.length < 2) return;
        GiveawayStore.Giveaway g;
        try {
            g = store.find(guild.getId(), Long.parseLong(args[1]));
        } catch (NumberFormatException e) {
            return;
        }
        if (g == null || !g.active() || g.endsAt() <= System.currentTimeMillis() / 1000) {
            Interactions.reply(event, "This giveaway has ended.");
            return;
        }
        if (member.getUser().isBot()) return;
        String refusal = entryProblem(guild, g, member);
        if (refusal != null) {
            Interactions.reply(event, refusal);
            return;
        }
        boolean entered = store.toggleEntry(g.id(), member.getId());
        Interactions.reply(event, entered ? "You're in! Good luck." : "You left the giveaway.");
    }

    private String entryProblem(Guild guild, GiveawayStore.Giveaway g, Member member) {
        if (g.requiredRoleId() != null && member.getRoles().stream().noneMatch(r -> r.getId().equals(g.requiredRoleId()))) {
            Role r = guild.getRoleById(g.requiredRoleId());
            return "You need the " + (r == null ? "required" : r.getName()) + " role to enter.";
        }
        if (g.linkedOnly() && links.getMinecraftNameByDiscordId(member.getId()) == null) {
            return "Link your Minecraft account first (/link) to enter this giveaway.";
        }
        return null;
    }

    /** Entries that still qualify when winners are picked (left the server, lost the role, unlinked: out). */
    private List<String> eligible(Guild guild, GiveawayStore.Giveaway g) {
        return store.entries(g.id()).stream().filter(id -> {
            Member m = guild.getMemberById(id);
            return m != null && entryProblem(guild, g, m) == null;
        }).collect(Collectors.toList());
    }

    /** Timer task: ends every giveaway that is due. */
    public void tick() {
        JDA current = jda.get();
        if (current == null || current.getStatus() != JDA.Status.CONNECTED) return;
        for (GiveawayStore.Giveaway g : store.due(System.currentTimeMillis() / 1000)) {
            if (!modules.isOn(g.guildId(), MODULE)) continue; // waits until the module is back on in that server
            finish(g, current.getSelfUser().getId());
        }
    }

    private boolean finish(GiveawayStore.Giveaway g, String actorId) {
        JDA current = jda.get();
        Guild guild = current == null ? null : current.getGuildById(g.guildId());
        if (guild == null) return false;
        List<String> winners = GiveawayRules.pick(eligible(guild, g), g.winners(), Collections.emptyList(), random);
        if (!store.end(g.id(), String.join(",", winners))) return false;
        audit.record(g.guildId(), actorId, "giveaway.end", "#" + g.id(), winners.isEmpty() ? "no winners" : String.join(",", winners));
        String text = winners.isEmpty() ? "Nobody entered, so there is no winner."
                : "Winner" + (winners.size() == 1 ? ": " : "s: ") + winners.stream().map(w -> "<@" + w + ">").collect(Collectors.joining(", "));
        editMessage(guild, g, EmbedUtil.base().setTitle("🎁 " + g.prize() + " (ended)").setDescription(text)
                .setFooter("Giveaway #" + g.id() + " · " + store.entryCount(g.id()) + " entries"));
        announce(guild, g, winners, false);
        return true;
    }

    private void editMessage(Guild guild, GiveawayStore.Giveaway g, EmbedBuilder embed) {
        TextChannel channel = guild.getTextChannelById(g.channelId());
        if (channel == null || g.messageId() == null) return;
        channel.editMessageEmbedsById(g.messageId(), embed.build()).setComponents(Collections.emptyList()).queue(ok -> { }, err -> { });
    }

    private void announce(Guild guild, GiveawayStore.Giveaway g, List<String> winners, boolean reroll) {
        TextChannel channel = guild.getTextChannelById(g.channelId());
        if (channel == null || !channel.canTalk() || winners.isEmpty()) return;
        String who = winners.stream().map(w -> "<@" + w + ">").collect(Collectors.joining(", "));
        channel.sendMessage("🎉 " + who + (reroll ? " won the reroll of **" : " won **") + g.prize() + "**! Please contact the staff.")
                .setAllowedMentions(EnumSet.of(Message.MentionType.USER)).queue(ok -> { }, err -> { });
    }
}
