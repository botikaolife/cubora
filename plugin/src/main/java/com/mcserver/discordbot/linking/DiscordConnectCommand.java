package com.mcserver.discordbot.linking;

import com.mcserver.discordbot.game.util.Msg;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.UUID;
import java.util.regex.Pattern;

/**
 * {@code /link} in Minecraft - links a Minecraft account to Discord, started from either side:
 * <ul>
 *   <li>no argument: gives a one-time code to DM to the bot;</li>
 *   <li>{@code /link <code>}: redeems a code made by Discord's {@code /link};</li>
 *   <li>{@code /link skip}: stops the join prompt for good (running it with no argument asks again).</li>
 * </ul>
 */
public class DiscordConnectCommand implements CommandExecutor {

    private static final Pattern CODE = Pattern.compile("\\d{6}");

    private final JavaPlugin plugin;
    private final LinkStore linkStore;
    private final LinkPromptStore promptStore;
    private final LinkEffects effects;

    public DiscordConnectCommand(JavaPlugin plugin, LinkStore linkStore, LinkPromptStore promptStore, LinkEffects effects) {
        this.plugin = plugin;
        this.linkStore = linkStore;
        this.promptStore = promptStore;
        this.effects = effects;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            Msg.raw(sender, "Only players can link a Discord account.");
            return true;
        }
        LinkPrompt.Action action = LinkPrompt.parse(args);
        if (action != LinkPrompt.Action.SKIP && !linkStore.policy().open()) {
            Msg.raw(player, "§cAccount linking is turned off on this server.");
            return true;
        }
        if (action == LinkPrompt.Action.SKIP) {
            promptStore.skipAsync(player.getUniqueId());
            Msg.raw(player, "§7Okay, I won't ask again. You can still link any time with §e/link§7.");
            return true;
        }
        if (action == LinkPrompt.Action.START) {
            if (!linkStore.mayIssueCode(player.getUniqueId().toString())) {
                Msg.raw(player, "§cYou asked for too many codes. Wait ten minutes and try again.");
                return true;
            }
            promptStore.clearSkipAsync(player.getUniqueId());
            linkStore.recordPlayerAsync(player.getUniqueId(), player.getName());
            String code = linkStore.createLinkCode(player.getUniqueId());
            Msg.raw(player, "§aYour link code is §e" + code + "§a. Send it to the Discord bot in a direct message within " + linkStore.policy().codeSeconds() / 60 + " minutes.");
            Msg.raw(player, "§7Or run §e/link§7 in Discord and enter that code here with §e/link <code>§7.");
            return true;
        }
        redeem(player, args[0].trim());
        return true;
    }

    /** Redeems a code from Discord's /link. The database work stays off the main thread. */
    private void redeem(Player player, String code) {
        if (!CODE.matcher(code).matches()) {
            Msg.raw(player, "§cThat isn't a 6-digit code. Run §e/link§c in Discord to get one.");
            return;
        }
        UUID uuid = player.getUniqueId();
        String name = player.getName();
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            if (linkStore.isRateLimited(uuid.toString())) {
                tell(player, "§cToo many wrong codes. Wait a few minutes and try again.");
                return;
            }
            LinkStore.Redeemed result = linkStore.redeemFromMinecraft(code, uuid, name);
            String discordId = result.discordId();
            if (result.outcome() == LinkStore.Outcome.COOLDOWN) {
                tell(player, "§cOne of these accounts was linked to a different account recently. Try again in "
                        + LinkRules.waitText(result.waitSeconds()) + ", or ask staff.");
                return;
            }
            if (discordId == null) {
                tell(player, "§cThat code is invalid or has expired. Run §e/link§c in Discord again.");
                return;
            }
            tell(player, "§aLinked! Your Discord account is now connected to §e" + name + "§a.");
            effects.notifyLinked(discordId, uuid, name);
        });
    }

    private void tell(Player player, String message) {
        plugin.getServer().getScheduler().runTask(plugin, () -> Msg.raw(player, message));
    }
}
