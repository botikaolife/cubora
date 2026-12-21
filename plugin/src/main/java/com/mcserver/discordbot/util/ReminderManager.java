package com.mcserver.discordbot.util;

import net.dv8tion.jda.api.entities.channel.middleman.MessageChannel;

import java.time.Duration;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Schedules !remindme pings. In-memory only - reminders are lost on a server
 * restart. Persisting these across restarts is real Phase 10 work (needs a
 * file/DB-backed queue re-armed on onEnable); flagging rather than building
 * that here since it's a bigger, separate piece of scope.
 */
public class ReminderManager {

    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "DiscordBot-Reminders");
        t.setDaemon(true);
        return t;
    });

    public void schedule(MessageChannel channel, String userId, String reminderText, Duration delay) {
        scheduler.schedule(() ->
                channel.sendMessage("<@" + userId + "> ⏰ Reminder: " + reminderText)
                        .queue(unused -> { }, error -> { /* channel may be gone by now - nothing to do */ }),
                delay.toMillis(), TimeUnit.MILLISECONDS);
    }

    public void shutdown() {
        scheduler.shutdownNow();
    }
}
