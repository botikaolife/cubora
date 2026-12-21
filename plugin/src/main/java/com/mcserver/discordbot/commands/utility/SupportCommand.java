package com.mcserver.discordbot.commands.utility;

import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.commands.CommandContext;
import com.mcserver.discordbot.community.ManageServerCheck;
import com.mcserver.discordbot.support.RulesService;
import com.mcserver.discordbot.support.SupportAdmin;
import com.mcserver.discordbot.util.ArgsUtil;

/**
 * {@code /support}: Manage Server shows or changes how suggestions, reports and tickets behave (suggestion
 * channel, cooldowns, tickets per member). The reply is private. All checks are in {@link SupportAdmin}.
 */
public class SupportCommand implements BotCommand {

    private final SupportAdmin admin;

    public SupportCommand(SupportAdmin admin) {
        this.admin = admin;
    }

    @Override public String getName() { return "support"; }
    @Override public String getDescription() { return "Set the suggestion channel, cooldowns and ticket limit"; }
    @Override public String getUsage() { return "!support <status|suggestion-channel|suggestion-cooldown|report-cooldown|ticket-limit> [value]"; }
    @Override public String getExample() { return "!support suggestion-cooldown 120"; }
    @Override public String getCategory() { return "Moderation"; }

    @Override
    public void execute(CommandContext event, String[] args) {
        if (!ManageServerCheck.allowed(event)) return;
        String action = args.length == 0 ? SupportAdmin.STATUS : args[0];
        String channelId = event.getMentionedTextChannels().isEmpty() ? null : event.getMentionedTextChannels().get(0).getId();
        String value = args.length > 1 ? ArgsUtil.joinFrom(args, 1) : null;
        RulesService.Result result = admin.apply(event.getGuild().getId(), action, channelId, value);
        event.replyPrivate(result.message());
    }
}
