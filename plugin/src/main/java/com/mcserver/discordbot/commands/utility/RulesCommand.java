package com.mcserver.discordbot.commands.utility;

import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.commands.CommandContext;
import com.mcserver.discordbot.community.ManageServerCheck;
import com.mcserver.discordbot.support.RulesService;
import com.mcserver.discordbot.util.ArgsUtil;
import com.mcserver.discordbot.util.EmbedUtil;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;

import java.util.Locale;

/**
 * {@code /rules}: everyone sees the server rules, page by page. Changing them ({@code add}, {@code edit},
 * {@code remove}, {@code set}) and posting them into the rules channel ({@code post}) need Manage Server.
 * The rules live in the settings table (key {@code rules-text}); every rule check is in {@link RulesService}.
 */
public class RulesCommand implements BotCommand {

    private final RulesService rules;

    public RulesCommand(RulesService rules) {
        this.rules = rules;
    }

    @Override public String getName() { return "rules"; }
    @Override public String getDescription() { return "Show the server rules (staff can edit them)"; }
    @Override public String getUsage() { return "!rules [view [page]|add <text>|edit <number> <text>|remove <number>|set <rule | rule>|post [#channel]]"; }
    @Override public String getExample() { return "!rules edit 2 Be kind in chat and in voice"; }
    @Override public String getCategory() { return "Utility"; }

    @Override
    public void execute(CommandContext event, String[] args) {
        String guildId = event.getGuild().getId();
        String action = args.length == 0 ? "view" : args[0].toLowerCase(Locale.ROOT);

        switch (action) {
            case "view" -> view(event, guildId, args.length > 1 ? args[1] : null);
            case "add", "edit", "remove", "set", "post" -> {
                if (!ManageServerCheck.allowed(event)) return;
                manage(event, guildId, action, args);
            }
            default -> {
                // "!rules 2" is a short form of "!rules view 2".
                if (action.matches("\\d{1,3}")) view(event, guildId, action);
                else event.replyPrivate("Usage: `" + getUsage() + "`");
            }
        }
    }

    private void manage(CommandContext event, String guildId, String action, String[] args) {
        switch (action) {
            case "add" -> reply(event, rules.add(guildId, ArgsUtil.joinFrom(args, 1)));
            case "edit" -> reply(event, rules.edit(guildId, args.length > 1 ? args[1] : null, ArgsUtil.joinFrom(args, 2)));
            case "remove" -> reply(event, rules.remove(guildId, args.length > 1 ? args[1] : null));
            case "set" -> reply(event, rules.set(guildId, ArgsUtil.joinFrom(args, 1)));
            default -> post(event, guildId);
        }
    }

    private static void reply(CommandContext event, RulesService.Result result) {
        event.replyPrivate(result.message());
    }

    private void view(CommandContext event, String guildId, String requestedPage) {
        RulesService.Page page = rules.page(guildId, requestedPage);
        if (!page.ok()) {
            event.replyPrivate(page.error());
            return;
        }
        event.getChannel().sendMessageEmbeds(embed(page).build()).queue();
    }

    private void post(CommandContext event, String guildId) {
        String id = event.getMentionedTextChannels().isEmpty() ? rules.rulesChannelId(guildId)
                : event.getMentionedTextChannels().get(0).getId();
        if (id.isEmpty()) {
            event.replyPrivate("There is no rules channel. Mention one: `rules post #rules`, or run `/setup` to create it.");
            return;
        }
        TextChannel channel = event.getGuild().getTextChannelById(id);
        if (channel == null) {
            event.replyPrivate("I can't find that channel. Mention one: `rules post #rules`.");
            return;
        }
        int total = rules.page(guildId, "1").total();
        if (total == 0) {
            event.replyPrivate("This server has no rules yet. Add some with `rules add <text>`.");
            return;
        }
        for (int n = 1; n <= total; n++) {
            RulesService.Page page = rules.page(guildId, String.valueOf(n));
            channel.sendMessageEmbeds(embed(page).build()).queue(ok -> { },
                    error -> event.replyPrivate("Couldn't post the rules in " + channel.getAsMention() + ": " + error.getMessage()));
        }
        event.replyPrivate("Posted the rules in " + channel.getAsMention() + ".");
    }

    private static EmbedBuilder embed(RulesService.Page page) {
        EmbedBuilder embed = EmbedUtil.base().setTitle("\uD83D\uDCDC Server rules").setDescription(page.text());
        if (page.total() > 1) embed.setFooter("Page " + page.number() + " of " + page.total());
        return embed;
    }
}
