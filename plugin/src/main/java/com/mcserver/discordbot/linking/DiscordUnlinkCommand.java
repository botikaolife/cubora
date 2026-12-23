package com.mcserver.discordbot.linking;

import com.mcserver.discordbot.game.util.Msg;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.UUID;

/**
 * {@code /unlink} - removes the player's own Discord link from inside Minecraft
 * (the Discord-side twin is Discord's own {@code /unlink}). The Linked role is taken away too.
 * Self-service only: there is no way to unlink somebody else from here.
 */
public class DiscordUnlinkCommand implements CommandExecutor {

    private final JavaPlugin plugin;
    private final LinkStore linkStore;
    private final LinkEffects effects;

    public DiscordUnlinkCommand(JavaPlugin plugin, LinkStore linkStore, LinkEffects effects) {
        this.plugin = plugin;
        this.linkStore = linkStore;
        this.effects = effects;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            Msg.raw(sender, "Only players can unlink a Discord account.");
            return true;
        }
        UUID uuid = player.getUniqueId();
        // Database work stays off the main thread; only the reply goes back to it.
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            String discordId = linkStore.getDiscordId(uuid);
            if (discordId == null) {
                tell(player, "§7Your Minecraft account isn't linked to Discord. Use §e/link§7 to link it.");
                return;
            }
            linkStore.unlink(uuid);
            effects.applyUnlink(discordId);
            tell(player, "§aUnlinked. §7Use §e/link§7 if you want to link again.");
        });
        return true;
    }

    private void tell(Player player, String message) {
        try {
            plugin.getServer().getScheduler().runTask(plugin, () -> Msg.raw(player, message));
        } catch (IllegalStateException ignored) {
            // plugin is shutting down
        }
    }
}
