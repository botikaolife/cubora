package com.example.myaddon;

import com.mcserver.discordbot.api.CuboraApi;
import com.mcserver.discordbot.api.CuboraEconomy;
import com.mcserver.discordbot.api.event.CuboraMatchEndEvent;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.UUID;

/** A small Cubora addon to copy: one command, and a prize for whoever wins an arena match. */
public final class MyAddon extends JavaPlugin implements Listener {

    /** Money is in whole cents, so this is 50.00. */
    private static final long PRIZE = 5000;

    @Override
    public void onEnable() {
        Bukkit.getPluginManager().registerEvents(this, this);
    }

    /** Ask each time and don't keep it: the owner can switch the API off and on. Null while it is off. */
    private CuboraApi cubora() {
        return Bukkit.getServicesManager().load(CuboraApi.class);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        CuboraApi cubora = cubora();
        if (cubora == null) {
            sender.sendMessage("Cubora's developer API is off.");
            return true;
        }
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Cubora answers. Economy on: " + cubora.economy().isPresent());
            return true;
        }
        sender.sendMessage("Your clan: " + cubora.clan(player.getUniqueId()).orElse("none"));
        cubora.economy().ifPresent(money -> money.balance(player.getUniqueId())
                .thenAccept(cents -> player.sendMessage("You have " + money.format(cents))));
        return true;
    }

    @EventHandler
    public void onMatchEnd(CuboraMatchEndEvent event) {
        CuboraApi cubora = cubora();
        if (cubora == null) return;
        cubora.economy().ifPresent(money -> {
            for (UUID winner : event.getWinners()) pay(money, winner, "Won in " + event.getArena());
        });
    }

    private void pay(CuboraEconomy money, UUID winner, String reason) {
        money.deposit(this, winner, PRIZE, reason).thenAccept(result -> {
            Player player = Bukkit.getPlayer(winner);
            if (result == CuboraEconomy.Result.OK && player != null) {
                player.sendMessage("You got " + money.format(PRIZE) + " for winning!");
            }
        });
    }
}
