package com.mcserver.discordbot.game.twist;

import org.bukkit.entity.Player;
import org.bukkit.event.Listener;

import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * One funny twist: something that is different in a world. To add one, write a class like its neighbours in this folder
 * and name it in {@link Twists#ALL}; docs/TWISTS.md explains how.
 *
 * <p>A new object is made each time the twist begins in a world, so fields are the memory of that world. Every
 * {@code @EventHandler} method only hears about blocks, creatures and players in that world. Events about chat,
 * inventories and teleports come from everywhere; ask {@link Stage#has} first. Main thread only.
 */
public abstract class Twist implements Listener {

    /**
     * What people read about a twist, and how to make one.
     *
     * @param id    what is typed and stored: never change it
     * @param icon  the item in the menu, a name that Minecraft 1.20.1 knows
     * @param since the first version of Minecraft it works on, or null for all
     * @param works whether it works on this server
     */
    public record Info(String id, String name, String about, String icon, String since, BooleanSupplier check, Supplier<Twist> maker) {

        static Info of(String id, String name, String about, String icon, Supplier<Twist> maker) {
            return new Info(id, name, about, icon, null, () -> true, maker);
        }

        /** For what this version of Minecraft may not have yet. */
        Info needs(String version, BooleanSupplier has) {
            return new Info(id, name, about, icon, version, has, maker);
        }

        public boolean works() {
            return check.getAsBoolean();
        }
    }

    /** A twist that is a game with rounds: it waits until somebody types {@code /twist start}. */
    interface Round {

        /** Begins a round. Null when it does, or the reason why not. */
        String begin(String by);

        /** Ends the round. Null when it did, or the reason why not. */
        String end(String by);
    }

    /** The world and who is in it. Set before anything else is called. */
    protected Stage stage;

    /** The twist begins. */
    protected void start() { }

    /** Every second. */
    protected void second() { }

    /** Someone came into the world, or was there when the twist began. */
    protected void enter(Player player) { }

    /** Someone leaves the world or the server, or the twist ends: undo what was done to them. */
    protected void leave(Player player) { }

    /** The twist ends. {@link #leave} was called for everyone already. */
    protected void stop() { }
}
