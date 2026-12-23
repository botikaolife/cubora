package com.mcserver.discordbot.game.gameevent;

import org.bukkit.entity.Player;

/** A number everyone works towards. Reaching it pays the rewards; running out of time does not. */
final class GoalRunner extends Runner {

    private long done;
    private int told;

    GoalRunner(GameEvent event, EventsModule events) {
        super(event, events);
    }

    @Override
    String start() {
        done = event.total();
        told = quarter();
        return null;
    }

    private int quarter() {
        return (int) Math.min(4, done * 4 / event.number("amount"));
    }

    @Override
    void did(Player player, String task, String what) {
        if (!task.equals(event.option("do")) || !event.option("what").equals("any") && !event.option("what").equals(what)) return;
        event.score(player.getUniqueId(), player.getName(), 1);
        done++;
        if (quarter() == told) return;
        told = quarter();
        if (told >= 4) events.finish(event, true, "Reached: " + event.goal());
        else events.tellAll("§f" + event.title + "§7: " + told * 25 + "% done (" + done + " of " + event.option("amount") + ").");
    }

    @Override
    void timeUp() {
        events.finish(event, false, "Not reached: " + done + " of " + event.option("amount"));
    }
}
