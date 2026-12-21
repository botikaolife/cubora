package com.mcserver.discordbot.commands.server;

import com.mcserver.discordbot.admin.AdminGuard;
import com.mcserver.discordbot.admin.Tier;
import com.mcserver.discordbot.bridge.ChatBridge;
import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.commands.CommandContext;
import com.mcserver.discordbot.linking.LinkStore;
import com.mcserver.discordbot.util.ArgsUtil;

/** {@code !say <text>}: one line into Minecraft chat as {@code [Discord] Name: text}, even where the bridge channel isn't this one. */
public class SayCommand implements BotCommand {

    private final AdminGuard guard;
    private final ChatBridge chatBridge;
    private final LinkStore linkStore;

    public SayCommand(AdminGuard guard, ChatBridge chatBridge, LinkStore linkStore) {
        this.guard = guard;
        this.chatBridge = chatBridge;
        this.linkStore = linkStore;
    }

    @Override public String getName() { return "say"; }
    @Override public String getDescription() { return "Send a message to the Minecraft server chat"; }
    @Override public String getUsage() { return "!say <text>"; }
    @Override public String getExample() { return "!say Server restarts in 10 minutes"; }
    @Override public String getCategory() { return "Server"; }

    @Override
    public void execute(CommandContext event, String[] args) {
        if (!guard.require(event, Tier.HELPER)) return;
        String message = ChatBridge.sanitizeForMinecraft(ArgsUtil.joinFrom(args, 0), 256);
        if (message.isBlank()) {
            event.replyPrivate("Usage: `" + getUsage() + "`");
            return;
        }
        String minecraftName = linkStore.getMinecraftNameByDiscordId(event.getAuthor().getId());
        String display = minecraftName != null ? minecraftName
                : event.getMember() != null ? event.getMember().getEffectiveName() : event.getAuthor().getName();
        chatBridge.sendToMinecraft(ChatBridge.sanitizeForMinecraft(display, 32), message);
        event.replyPrivate("✅ Sent to Minecraft chat.");
    }
}
