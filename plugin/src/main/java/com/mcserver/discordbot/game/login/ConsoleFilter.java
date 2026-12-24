package com.mcserver.discordbot.game.login;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.Logger;
import org.apache.logging.log4j.core.filter.AbstractFilter;

import java.util.function.Predicate;

/**
 * Keeps typed passwords out of the console and the log file. Minecraft writes every command down before a plugin hears
 * of it, so cancelling the command is not enough.
 */
final class ConsoleFilter extends AbstractFilter {

    private final Predicate<String> waiting;

    /** @param waiting whether the player with this name is not logged in yet */
    ConsoleFilter(Predicate<String> waiting) {
        this.waiting = waiting;
    }

    void attach() {
        start();
        ((Logger) LogManager.getRootLogger()).get().addFilter(this);
    }

    void detach() {
        ((Logger) LogManager.getRootLogger()).get().removeFilter(this);
        stop();
    }

    @Override
    public Result filter(LogEvent event) {
        String line = event.getMessage() == null ? null : event.getMessage().getFormattedMessage();
        return line != null && LoginRules.secret(line, waiting) ? Result.DENY : Result.NEUTRAL;
    }
}
