package com.mcserver.discordbot.game.move;

import com.mcserver.discordbot.game.hook.Reflect;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.RegisteredServiceProvider;

import java.lang.reflect.Method;

/** Asks another money plugin, through Vault, what everyone has. Main thread. */
final class OtherMoney {

    private final Object provider;
    private final Method hasAccount;
    private final Method balance;
    final String name;

    private OtherMoney(RegisteredServiceProvider<?> of, Class<?> economy) throws ReflectiveOperationException {
        this.provider = of.getProvider();
        this.name = of.getPlugin().getName();
        this.hasAccount = Reflect.method(economy, "hasAccount", OfflinePlayer.class);
        this.balance = Reflect.method(economy, "getBalance", OfflinePlayer.class);
    }

    /** The first money plugin that is not Minecord, or null. */
    static OtherMoney find(Plugin minecord) {
        Plugin vault = Bukkit.getPluginManager().getPlugin("Vault");
        if (vault == null || !vault.isEnabled()) return null;
        try {
            Class<?> economy = Reflect.type(vault.getClass().getClassLoader(), "net.milkbowl.vault.economy.Economy");
            for (RegisteredServiceProvider<?> p : Bukkit.getServicesManager().getRegistrations(economy)) if (p.getPlugin() != minecord) return new OtherMoney(p, economy);
        } catch (ReflectiveOperationException | LinkageError e) {
            minecord.getLogger().warning("Vault does not fit this Minecord version: " + e);
        }
        return null;
    }

    /** Cents, or null when they have no account there. */
    Long cents(OfflinePlayer who) {
        if (!Boolean.TRUE.equals(Reflect.call(hasAccount, provider, who))) return null;
        double amount = (Double) Reflect.call(balance, provider, who);
        return Double.isFinite(amount) ? EssentialsFiles.cents(java.math.BigDecimal.valueOf(amount).toPlainString()) : null;
    }
}
