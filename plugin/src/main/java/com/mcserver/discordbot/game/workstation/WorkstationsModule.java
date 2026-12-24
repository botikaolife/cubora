package com.mcserver.discordbot.game.workstation;

import com.mcserver.discordbot.game.util.Msg;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.List;

/** The {@code workstations} module: {@code /craft}, {@code /anvil} and friends open a workstation without placing its block. */
public final class WorkstationsModule implements CommandExecutor {

    /** Command names, as in plugin.yml. */
    public static final List<String> COMMANDS = List.of("workbench", "anvil", "smithing", "stonecutter", "loom", "cartography", "grindstone");

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            Msg.err(sender, "Only players can use a workstation.");
            return true;
        }
        switch (command.getName()) {
            case "workbench" -> player.openWorkbench(null, true);
            case "anvil" -> player.openAnvil(null, true);
            case "smithing" -> player.openSmithingTable(null, true);
            case "stonecutter" -> player.openStonecutter(null, true);
            case "loom" -> player.openLoom(null, true);
            case "cartography" -> player.openCartographyTable(null, true);
            default -> player.openGrindstone(null, true);
        }
        return true;
    }
}
