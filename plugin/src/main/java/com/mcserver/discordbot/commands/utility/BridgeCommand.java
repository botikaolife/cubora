package com.mcserver.discordbot.commands.utility;

import com.mcserver.discordbot.bridge.BridgeEvent;
import com.mcserver.discordbot.bridge.ChatBridge;
import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.commands.CommandContext;
import com.mcserver.discordbot.settings.SettingsService;
import com.mcserver.discordbot.util.SettingsStore;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;

/**
 * {@code !bridge [#channel|off]} - shows, changes or disables the Minecraft
 * chat bridge channel at runtime. The choice is stored in the settings table
 * and wins over {@code bridge.channel-id} in config.yml.
 */
public class BridgeCommand implements BotCommand {

    private final SettingsStore settings;
    private final ChatBridge bridge;

    private final SettingsService shared;

    public BridgeCommand(SettingsStore settings, ChatBridge bridge, SettingsService shared) {
        this.shared = shared;
        this.settings = settings;
        this.bridge = bridge;
    }

    @Override public String getName() { return "bridge"; }
    @Override public String getDescription() { return "Set the Minecraft chat bridge channel and choose what it relays"; }
    @Override public String getUsage() { return "!bridge [#channel | off | <chat|join-quit|deaths|advancements|server|discord> <on|off>]"; }
    @Override public String getExample() { return "!bridge #general"; }
    @Override public String getCategory() { return "Utility"; }

    @Override
    public void execute(CommandContext event, String[] args) {
        Member member = event.getMember();
        Guild guild = event.getGuild();
        if (member == null || guild == null || !member.hasPermission(Permission.MANAGE_SERVER)) {
            event.replyPrivate("You need the Manage Server permission to use this command.");
            return;
        }

        BridgeEvent toggle = args.length == 2 ? BridgeEvent.byLabel(args[0]) : null;
        if (toggle != null && (args[1].equalsIgnoreCase("on") || args[1].equalsIgnoreCase(ChatBridge.OFF))) {
            boolean on = args[1].equalsIgnoreCase("on");
            shared.set(toggle.key(), Boolean.toString(on), "discord:" + member.getId());
            event.replyPrivate("Bridge `" + toggle.label() + "` is now **" + (on ? "on" : "off") + "**."
                    + (bridge.moduleOn() ? "" : " The chat bridge module is off, so nothing is relayed yet."));
            return;
        }
        if (args.length > 1) {
            event.replyPrivate("Usage: `" + getUsage() + "`");
            return;
        }

        if (!event.getMentionedTextChannels().isEmpty()) {
            TextChannel target = event.getMentionedTextChannels().get(0);
            if (!target.canTalk()) {
                event.replyPrivate("I can't send messages in " + target.getAsMention() + ". Give me access there first.");
                return;
            }
            // Joins, deaths and advancements are embeds.
            if (!guild.getSelfMember().hasPermission(target, Permission.MESSAGE_EMBED_LINKS)) {
                event.replyPrivate("I need the Embed Links permission in " + target.getAsMention() + ".");
                return;
            }
            bridge.choose(settings, guild, target.getId());
            int others = bridge.channelIds().size() - 1;
            event.replyPrivate("Bridge channel of this Discord server set to " + target.getAsMention() + "."
                    + (others > 0 ? " " + others + " other Discord server(s) share the same chat." : ""));
            return;
        }

        if (args.length > 0 && args[0].equalsIgnoreCase(ChatBridge.OFF)) {
            bridge.choose(settings, guild, null);
            event.replyPrivate("Bridge switched off for this Discord server. Use `bridge #channel` to turn it back on.");
            return;
        }

        if (args.length > 0) {
            event.replyPrivate("Usage: `" + getUsage() + "`");
            return;
        }

        String current = bridge.channelIn(guild);
        StringBuilder reply = new StringBuilder(current == null
                ? "The bridge is **off** here. Use `bridge #channel` to pick a channel."
                : "The bridge channel is <#" + current + ">.");
        if (bridge.channelIds().size() > (current == null ? 0 : 1)) reply.append("\nConnected Discord servers: ").append(bridge.channelIds().size()).append('.');
        long delay = bridge.lastDelayMillis();
        reply.append("\nDelay: Discord ping ").append(guild.getJDA().getGatewayPing()).append(" ms, last Minecraft message ")
                .append(delay < 0 ? "not measured yet" : "arrived in " + delay + " ms").append('.');
        if (!bridge.moduleOn()) reply.append("\nThe chat bridge module is off. Turn it on with `/settings` in game.");
        reply.append('\n');
        for (BridgeEvent e : BridgeEvent.values()) {
            reply.append('`').append(e.label()).append("` ").append(shared.getBoolean(e.key()) ? "on" : "off").append("  ");
        }
        event.replyPrivate(reply.toString().trim());
    }
}
