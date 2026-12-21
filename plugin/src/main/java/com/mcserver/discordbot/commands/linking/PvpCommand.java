package com.mcserver.discordbot.commands.linking;

import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.commands.CommandContext;
import com.mcserver.discordbot.linking.LinkStore;
import com.mcserver.discordbot.pvp.PvpCooldown;
import com.mcserver.discordbot.pvp.PvpRules;
import com.mcserver.discordbot.pvp.PvpStore;

import java.util.UUID;

/** {@code !pvp [on|off]} - the Discord side of the in-game PvP toggle (needs a linked account). */
public class PvpCommand implements BotCommand {

    private final LinkStore linkStore;
    private final PvpStore pvpStore;
    private final PvpCooldown cooldown;

    public PvpCommand(LinkStore linkStore, PvpStore pvpStore) {
        this(linkStore, pvpStore, new PvpCooldown(0));
    }

    public PvpCommand(LinkStore linkStore, PvpStore pvpStore, PvpCooldown cooldown) {
        this.linkStore = linkStore;
        this.pvpStore = pvpStore;
        this.cooldown = cooldown;
    }

    @Override public String getName() { return "pvp"; }
    @Override public String getDescription() { return "Turn PvP on or off for your linked Minecraft account"; }
    @Override public String getUsage() { return "!pvp [on|off]"; }
    @Override public String getExample() { return "!pvp off"; }
    @Override public String getCategory() { return "Utility"; }

    @Override
    public void execute(CommandContext event, String[] args) {
        UUID uuid = linkStore.getUuidByDiscordId(event.getAuthor().getId());
        if (uuid == null) {
            event.replyPrivate("Link your account first: run `/link` here, or `/link` in Minecraft (both are the same name on each side).");
            return;
        }

        if (args.length == 0) {
            event.replyPrivate("PvP is currently **" + (pvpStore.isEnabled(uuid) ? "on" : "off") + "**. Use `pvp on` or `pvp off`.");
            return;
        }

        String choice = args[0].toLowerCase();
        if (!choice.equals("on") && !choice.equals("off")) {
            event.replyPrivate("Usage: `" + getUsage() + "`");
            return;
        }
        boolean enable = choice.equals("on");
        if (enable == pvpStore.isEnabled(uuid)) {
            event.replyPrivate("PvP is already **" + (enable ? "on" : "off") + "**.");
            return;
        }
        long now = System.currentTimeMillis();
        long wait = cooldown.remainingSeconds(uuid, now);
        if (wait > 0) {
            event.replyPrivate(PvpRules.cooldownMessage(wait));
            return;
        }
        cooldown.markToggled(uuid, now);
        pvpStore.setEnabled(uuid, enable);
        event.replyPrivate("PvP is now **" + (enable ? "on" : "off") + "**.");
    }
}
