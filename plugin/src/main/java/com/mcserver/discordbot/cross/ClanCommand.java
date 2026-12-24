package com.mcserver.discordbot.cross;

import com.mcserver.discordbot.admin.Tier;
import com.mcserver.discordbot.commands.SlashCapable;
import com.mcserver.discordbot.game.clan.ClanBook;
import com.mcserver.discordbot.game.clan.ClanBook.Clan;
import com.mcserver.discordbot.game.clan.ClanBook.Sort;
import com.mcserver.discordbot.game.clan.ClanRules;
import com.mcserver.discordbot.game.clan.ClanStore;
import com.mcserver.discordbot.game.util.Money;
import com.mcserver.discordbot.guild.Interactions;
import com.mcserver.discordbot.util.EmbedUtil;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.channel.ChannelType;
import net.dv8tion.jda.api.entities.channel.concrete.Category;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.interactions.commands.OptionMapping;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.build.CommandData;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import net.dv8tion.jda.api.interactions.commands.build.OptionData;
import net.dv8tion.jda.api.interactions.commands.build.SubcommandData;

import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/** {@code /clan} on Discord: everyone can look; admins set up the roles and channels. */
public final class ClanCommand implements CrossCommand, SlashCapable {

    private final CrossContext ctx;
    private final ClanSyncStore store;
    private final ClanStore clans;
    private final ClanSync sync;

    public ClanCommand(CrossContext ctx, ClanSyncStore store, ClanStore clans, ClanSync sync) {
        this.ctx = ctx;
        this.store = store;
        this.clans = clans;
        this.sync = sync;
    }

    @Override public String getName() { return "team"; }
    @Override public String getDescription() { return "Look at Minecraft teams and give them roles and channels here"; }
    @Override public String getUsage() { return "/team <info|top|setup|status|off|cleanup>"; }
    @Override public String getExample() { return "/team info team:Wolves"; }

    @Override
    public CommandData getSlashData() {
        OptionData by = new OptionData(OptionType.STRING, "by", "What to rank by (default: level)", false);
        for (Sort s : Sort.values()) by.addChoice(s.name().toLowerCase(Locale.ROOT), s.name());
        return Commands.slash("team", getDescription()).addSubcommands(
                new SubcommandData("info", "Show a team, or your own").addOptions(
                        new OptionData(OptionType.STRING, "team", "Name or tag", false).setMaxLength(16)),
                new SubcommandData("top", "Show the best teams").addOptions(by),
                new SubcommandData("setup", "Give teams a role and a private channel (admins)").addOptions(
                        new OptionData(OptionType.CHANNEL, "category", "Where team channels go", true).setChannelTypes(ChannelType.CATEGORY),
                        new OptionData(OptionType.BOOLEAN, "channels", "Make a private channel per team (default: yes)", false),
                        new OptionData(OptionType.BOOLEAN, "chat", "Pass team chat both ways in those channels (default: yes)", false),
                        new OptionData(OptionType.INTEGER, "min_members", "Members a team needs first (default: 2)", false).setRequiredRange(1, 500),
                        new OptionData(OptionType.BOOLEAN, "delete_channels", "Delete the channel of a disbanded team (default: no, staff keep it)", false)),
                new SubcommandData("status", "Show the setup and any problem (admins)"),
                new SubcommandData("off", "Stop following teams; roles and channels stay (admins)"),
                new SubcommandData("cleanup", "Remove the team roles the bot made, and stop (admins)").addOptions(
                        new OptionData(OptionType.BOOLEAN, "delete_channels", "Also delete the team channels with all their messages", true)));
    }

    @Override
    public void executeSlash(SlashCommandInteractionEvent event) {
        Guild guild = ctx.guildOf(event, CrossModules.CLANSYNC);
        if (guild == null) return;
        String sub = event.getSubcommandName() == null ? "info" : event.getSubcommandName();
        boolean look = sub.equals("info") || sub.equals("top");
        if (!look && !ctx.tier(event.getMember()).atLeast(Tier.ADMIN)) {
            Interactions.reply(event, CrossContext.needs(Tier.ADMIN));
            return;
        }
        if (look && !ctx.running(ClanSync.MINECRAFT_MODULE)) {
            Interactions.reply(event, "Teams are switched off on the Minecraft server.");
            return;
        }
        switch (sub) {
            case "info" -> ctx.answer(event, () -> info(event));
            case "top" -> ctx.answer(event, () -> top(event));
            case "setup" -> setup(event, guild);
            case "off" -> {
                ctx.config.setFlag(guild.getId(), ClanSync.ON, false);
                ctx.audit(guild, event.getUser(), "clansync.off", "", "");
                ctx.tasks.later(0, sync::tick); // chat stops too
                Interactions.reply(event, "Stopped following teams. Roles and channels stay as they are; `/team cleanup` removes them.");
            }
            case "cleanup" -> cleanUp(event, guild);
            default -> ctx.answer(event, () -> status(guild));
        }
    }

    private CrossContext.Reply info(SlashCommandInteractionEvent event) {
        ClanBook book = clans.load();
        String name = event.getOption("team", OptionMapping::getAsString);
        CrossContext.Person me = name == null ? ctx.byDiscord(event.getUser().getId()) : null;
        Clan c = name != null ? book.find(name.trim()) : me == null ? null : book.of(me.uuid());
        if (c == null) {
            return CrossContext.Reply.of(name != null ? "No team is called that." : me == null
                    ? "Link your Minecraft account with `/link` to see your team, or name one." : "You are not in a team. `/team create` in Minecraft starts one.");
        }
        String members = c.members().stream().map(m -> (m.role() == ClanBook.Role.MEMBER ? "" : m.role() == ClanBook.Role.LEADER ? "👑 " : "⭐ ") + plain(m.name()))
                .collect(Collectors.joining(", "));
        EmbedBuilder embed = EmbedUtil.base().setTitle("[" + c.tag + "] " + c.name)
                .setDescription(c.description.isEmpty() ? null : plain(c.description))
                .addField("Members (" + c.members().size() + ")", CrossContext.clip(members.isEmpty() ? "none" : members, 1000), false);
        if (ctx.setting("clans.levels")) embed.addField("Level", level(c) + " (" + c.xp + " XP, " + c.kills + " kills)", true);
        if (c.is(ClanBook.Flag.OPEN)) embed.addField("Open", "Anyone can join with `/team join " + c.name + "` in Minecraft", true);
        return CrossContext.Reply.of(embed.build());
    }

    private static String plain(String text) {
        return com.mcserver.discordbot.bridge.BridgeFormat.escapeMarkdown(text);
    }

    private int level(Clan c) {
        return ClanRules.level(c.xp, ctx.game.settings().getInt("clans.max-level"));
    }

    private CrossContext.Reply top(SlashCommandInteractionEvent event) {
        Sort by = Sort.valueOf(event.getOption("by", Sort.LEVEL.name(), OptionMapping::getAsString));
        List<Clan> all = clans.load().ranked(by);
        if (all.isEmpty()) return CrossContext.Reply.of("There are no teams yet.");
        StringBuilder sb = new StringBuilder();
        int n = 0;
        for (Clan c : all) {
            if (++n > 10) break;
            String score = switch (by) {
                case LEVEL -> "level " + level(c) + ", " + c.xp + " XP";
                case MEMBERS -> c.members().size() + " members";
                case KILLS -> c.kills + " kills";
                case BANK -> Money.format(c.bank, ctx.game.config().currencySymbol());
            };
            sb.append(n).append(". **[").append(c.tag).append("] ").append(plain(c.name)).append("** ").append(score).append('\n');
        }
        return CrossContext.Reply.of(EmbedUtil.base().setTitle("Teams by " + by.name().toLowerCase(Locale.ROOT)).setDescription(sb.toString()).build());
    }

    private void setup(SlashCommandInteractionEvent event, Guild guild) {
        String id = guild.getId();
        boolean channels = event.getOption("channels", true, OptionMapping::getAsBoolean);
        boolean chat = event.getOption("chat", true, OptionMapping::getAsBoolean);
        String missing = ClanSync.missing(guild, channels);
        if (missing != null) {
            Interactions.reply(event, missing);
            return;
        }
        if (!(event.getOption("category", OptionMapping::getAsChannel) instanceof Category category)) {
            Interactions.reply(event, "Pick a channel category.");
            return;
        }
        ctx.config.set(id, ClanSync.CATEGORY, category.getId());
        ctx.config.setFlag(id, ClanSync.CHANNELS, channels);
        ctx.config.setFlag(id, ClanSync.CHAT, chat);
        ctx.config.setFlag(id, ClanSync.DELETE, event.getOption("delete_channels", false, OptionMapping::getAsBoolean));
        ctx.config.set(id, ClanSync.MIN_MEMBERS, String.valueOf(event.getOption("min_members", 2L, OptionMapping::getAsLong)));
        ctx.config.setFlag(id, ClanSync.ON, true);
        ctx.audit(guild, event.getUser(), "clansync.setup", category.getName(), "channels " + channels + ", chat " + chat);
        ctx.tasks.later(0, sync::tick);
        Interactions.reply(event, "Teams get a role" + (channels ? " and a private channel in **" + category.getName() + "**" : "") + ", a few each minute."
                + " Linked members get the role by themselves. Discord admins can always read team channels."
                + (channels && chat ? " Team chat goes both ways there." : "")
                + (ctx.running(ClanSync.MINECRAFT_MODULE) ? "" : " Teams are still switched off in Minecraft: `/settings set clans.enabled on`."));
    }

    private CrossContext.Reply status(Guild guild) {
        String id = guild.getId();
        if (!sync.setUp(id)) return CrossContext.Reply.of("Teams are not followed here. `/team setup` starts it.");
        String problem = sync.problem(id);
        String category = ctx.config.id(id, ClanSync.CATEGORY);
        return CrossContext.Reply.of("Following teams with at least " + ctx.config.number(id, ClanSync.MIN_MEMBERS, 2, 1, 500) + " members, "
                + store.links(id).size() + " of at most " + ctx.game.settings().getInt("clansync.max-clans") + " so far."
                + "\nPrivate channels: " + (ctx.config.flag(id, ClanSync.CHANNELS, true) ? "on, in <#" + category + ">" : "off")
                + "\nClan chat both ways: " + (ctx.config.flag(id, ClanSync.CHAT, true) ? "on" : "off")
                + "\nWhen a team ends its channel is " + (ctx.config.flag(id, ClanSync.DELETE, false) ? "deleted." : "kept for staff.")
                + (ctx.running(ClanSync.MINECRAFT_MODULE) ? "" : "\n⚠️ Teams are switched off in Minecraft, so nothing changes now.")
                + (problem == null ? "" : "\n⚠️ " + problem));
    }

    private void cleanUp(SlashCommandInteractionEvent event, Guild guild) {
        boolean channels = event.getOption("delete_channels", false, OptionMapping::getAsBoolean);
        ctx.config.setFlag(guild.getId(), ClanSync.ON, false);
        ctx.audit(guild, event.getUser(), "clansync.cleanup", "", channels ? "with channels" : "roles only");
        event.deferReply(true).queue(ok -> { }, err -> { });
        ctx.tasks.later(0, () -> {
            try {
                int n = sync.cleanUp(guild, channels);
                Interactions.reply(event, "Removed the roles of " + n + " team" + (n == 1 ? "" : "s") + (channels ? " and their channels." : ". Their channels are kept for staff."));
            } catch (RuntimeException e) {
                Interactions.reply(event, "Discord refused part of it: " + e.getMessage() + ". Run it again for the rest.");
            }
        });
    }
}
