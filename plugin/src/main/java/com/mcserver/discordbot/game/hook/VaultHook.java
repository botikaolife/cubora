package com.mcserver.discordbot.game.hook;

import com.mcserver.discordbot.game.GameConfig;
import com.mcserver.discordbot.game.economy.EconomyService;
import com.mcserver.discordbot.game.economy.EconomyStore;
import com.mcserver.discordbot.game.util.Money;
import com.mcserver.discordbot.game.util.PlayerDirectory;
import com.mcserver.discordbot.settings.SettingsService;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.ServicePriority;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.UUID;

/**
 * The {@code vault} module: Minecord's money as a Vault economy. Vault's interface is filled in at runtime, so Vault is
 * not needed to build Minecord. Vault expects an answer at once, so a payment is one short database transaction on the
 * calling thread; that is the only way to promise that the money is really there.
 */
final class VaultHook extends Hook {

    private static final String ECONOMY = "net.milkbowl.vault.economy.Economy";
    private static final String LEDGER = "VAULT";

    private final EconomyService economy;
    private final GameConfig config;
    private final SettingsService settings;
    private final PlayerDirectory directory;
    private Class<?> type;
    private Object provider;
    private Constructor<?> response;
    private Object success;
    private Object failure;
    private Object missing;

    VaultHook(Plugin plugin, EconomyService economy, GameConfig config, SettingsService settings, PlayerDirectory directory) {
        super(plugin, "vault", "Vault", "Vault");
        this.economy = economy;
        this.config = config;
        this.settings = settings;
        this.directory = directory;
    }

    @Override
    protected void attach(Plugin other) throws Exception {
        ClassLoader loader = other.getClass().getClassLoader();
        type = Reflect.type(loader, ECONOMY);
        Class<?> responseType = Reflect.type(loader, "net.milkbowl.vault.economy.EconomyResponse");
        Class<?> outcome = Reflect.type(loader, "net.milkbowl.vault.economy.EconomyResponse$ResponseType");
        response = responseType.getConstructor(double.class, double.class, outcome, String.class);
        success = constant(outcome, "SUCCESS");
        failure = constant(outcome, "FAILURE");
        missing = constant(outcome, "NOT_IMPLEMENTED");
        provider = Proxy.newProxyInstance(loader, new Class<?>[] {type}, (self, method, args) -> answer(self, method, args));
        register(type, provider);
    }

    private <T> void register(Class<T> as, Object it) {
        Bukkit.getServicesManager().register(as, as.cast(it), plugin, settings.getBoolean("vault.prefer") ? ServicePriority.Highest : ServicePriority.Low);
    }

    @Override
    protected void detach() {
        Bukkit.getServicesManager().unregister(type, provider);
        provider = null;
    }

    /** Which money other plugins use now: ours, or the name of the other one. */
    String inUse() {
        RegisteredServiceProvider<?> now = type == null ? null : Bukkit.getServicesManager().getRegistration(type);
        return now == null || now.getProvider() == provider ? null : now.getPlugin().getName();
    }

    private static Object constant(Class<?> type, String name) {
        for (Object c : type.getEnumConstants()) if (((Enum<?>) c).name().equals(name)) return c;
        throw new IllegalStateException("Vault has no " + name);
    }

    private Object respond(double amount, long balance, Object kind, String error) throws ReflectiveOperationException {
        return response.newInstance(amount, VaultMoney.amount(Math.max(0, balance)), kind, error);
    }

    /** One call of Vault's interface. Each question exists for a name and for a player, with and without a world. */
    private Object answer(Object self, Method method, Object[] args) throws ReflectiveOperationException {
        String name = method.getName();
        switch (name) {
            case "equals" -> { return args[0] == self; }
            case "hashCode" -> { return System.identityHashCode(self); }
            case "toString" -> { return "Minecord economy"; }
            case "isEnabled" -> { return provider != null; }
            case "getName" -> { return "Minecord"; }
            case "hasBankSupport" -> { return false; }
            case "fractionalDigits" -> { return 2; }
            case "currencyNameSingular", "currencyNamePlural" -> { return config.currencySymbol(); }
            case "getBanks" -> { return List.of(); }
            case "format" -> {
                double amount = (Double) args[0];
                return Double.isFinite(amount) ? Money.format(Math.round(amount * 100), config.currencySymbol()) : String.valueOf(amount);
            }
            default -> { }
        }
        UUID who = args == null || args.length == 0 ? null : account(args[0]);
        return switch (name) {
            case "hasAccount" -> who != null && economy.store().find(who) != null;
            case "createPlayerAccount" -> {
                if (who == null) yield false;
                economy.openNow(who, start(who));
                yield true;
            }
            case "getBalance" -> VaultMoney.amount(balance(who));
            case "has" -> {
                long cents = VaultMoney.cents((Double) args[args.length - 1], true);
                yield cents >= 0 && balance(who) >= cents;
            }
            case "withdrawPlayer" -> move(who, (Double) args[args.length - 1], false);
            case "depositPlayer" -> move(who, (Double) args[args.length - 1], true);
            default -> {
                if (method.getReturnType() == response.getDeclaringClass()) yield respond(0, 0, missing, "Minecord has no shared banks for other plugins");
                throw new UnsupportedOperationException("Vault asked Minecord for " + name);
            }
        };
    }

    private UUID account(Object who) {
        if (who instanceof OfflinePlayer p) return p.getUniqueId();
        if (!(who instanceof String name)) return null;
        OfflinePlayer online = Bukkit.getPlayerExact(name);
        if (online != null) return online.getUniqueId();
        PlayerDirectory.Known known = directory.find(name);
        return known == null ? null : known.uuid();
    }

    /** Accounts that plugins make for towns or taxes start empty; only people get the starting balance. */
    private long start(UUID who) {
        OfflinePlayer p = Bukkit.getOfflinePlayer(who);
        return p.isOnline() || p.hasPlayedBefore() ? economy.startingCents() : 0;
    }

    private long balance(UUID who) {
        if (who == null) return 0;
        Long cached = economy.balanceIfAvailable(who);
        if (cached != null) return cached;
        Long stored = economy.store().find(who);
        return stored == null ? start(who) : stored;
    }

    private Object move(UUID who, double amount, boolean give) throws ReflectiveOperationException {
        long cents = VaultMoney.cents(amount, !give);
        if (who == null) return respond(0, 0, failure, "Minecord does not know that player");
        if (cents < 0) return respond(0, balance(who), failure, "That is not an amount that can be paid");
        if (cents == 0) return respond(0, balance(who), success, null);
        EconomyStore.Result r;
        try {
            r = economy.pluginNow(who, give, cents, LEDGER, "vault", "Through Vault", start(who));
        } catch (RuntimeException e) {
            plugin.getLogger().warning("A payment through Vault failed: " + e.getMessage());
            return respond(0, 0, failure, "Database error; nothing was changed");
        }
        return switch (r.status()) {
            case OK -> respond(VaultMoney.amount(cents), give ? r.toAfter() : r.fromAfter(), success, null);
            case INSUFFICIENT_FUNDS -> respond(0, r.fromAfter(), failure, "Not enough money");
            case RECEIVER_FULL -> respond(0, r.toAfter(), failure, "Nobody can hold that much money");
            default -> respond(0, balance(who), failure, "That is not an amount that can be paid");
        };
    }
}
