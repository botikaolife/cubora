package com.mcserver.discordbot.api;

import org.bukkit.plugin.Plugin;

import java.util.OptionalLong;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Minecord's money. Amounts are whole cents: 12.50 is 1250. Every change is written down with your plugin's name, for
 * {@code /ecolog}.
 */
public interface MinecordEconomy {

    enum Result {
        OK,
        /** They have less than that. Nothing was changed. */
        NOT_ENOUGH,
        /** Nobody can hold that much. Nothing was changed. */
        TOO_MUCH,
        /** Zero or a negative amount, or the same player twice. */
        INVALID,
        /** The owner does not let plugins change money ({@code api.money-changes}). */
        NOT_ALLOWED,
        /** The database failed. Nothing was changed. */
        FAILED
    }

    /** The balance of someone who is online, without waiting. Empty right after they joined. */
    OptionalLong cachedBalance(UUID player);

    CompletableFuture<Long> balance(UUID player);

    CompletableFuture<Result> deposit(Plugin by, UUID player, long cents, String reason);

    CompletableFuture<Result> withdraw(Plugin by, UUID player, long cents, String reason);

    CompletableFuture<Result> transfer(Plugin by, UUID from, UUID to, long cents, String reason);

    /** An amount as Minecord writes it, such as $1,250.50. */
    String format(long cents);
}
