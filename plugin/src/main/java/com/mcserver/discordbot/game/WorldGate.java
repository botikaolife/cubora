package com.mcserver.discordbot.game;

import org.bukkit.World;
import org.bukkit.event.Event;
import org.bukkit.event.EventException;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockEvent;
import org.bukkit.event.entity.EntityEvent;
import org.bukkit.event.hanging.HangingEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.vehicle.VehicleEvent;
import org.bukkit.plugin.EventExecutor;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.HashSet;
import java.util.Set;
import java.util.function.BiPredicate;

/**
 * Switches a module off in single worlds: its listeners do not hear what happens there. Only events that are play in
 * the world are held back. Joining, leaving, changing worlds, teleports, respawning, chat and everything about open
 * inventories always arrive, because modules keep their books by them and an unheard click could take items out of a menu.
 */
final class WorldGate {

    private WorldGate() { }

    /** Registers a listener like Bukkit does. {@code off} is asked with the world's name and the module's id. */
    static void register(Plugin plugin, Listener listener, String moduleId, BiPredicate<String, String> off) {
        for (Method method : handlers(listener.getClass())) {
            EventHandler how = method.getAnnotation(EventHandler.class);
            Class<? extends Event> type = method.getParameterTypes()[0].asSubclass(Event.class);
            method.setAccessible(true);
            EventExecutor call = (l, event) -> {
                if (!type.isInstance(event)) return; // events share a handler list with their parent
                World world = worldOf(event);
                if (world != null && off.test(world.getName(), moduleId)) return;
                try {
                    method.invoke(l, event);
                } catch (InvocationTargetException e) {
                    throw new EventException(e.getCause());
                } catch (IllegalAccessException e) {
                    throw new EventException(e);
                }
            };
            plugin.getServer().getPluginManager().registerEvent(type, listener, how.priority(), call, plugin, how.ignoreCancelled());
        }
    }

    /** Every handler of a class and its parents; one that a child replaces counts once. */
    static Set<Method> handlers(Class<?> type) {
        Set<Method> out = new HashSet<>();
        Set<String> seen = new HashSet<>();
        for (Class<?> c = type; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Method m : c.getDeclaredMethods()) {
                if (m.isBridge() || m.isSynthetic() || m.getParameterCount() != 1 || !Event.class.isAssignableFrom(m.getParameterTypes()[0])) continue;
                boolean first = seen.add(m.getName() + m.getParameterTypes()[0].getName());
                if (first && m.isAnnotationPresent(EventHandler.class)) out.add(m);
            }
        }
        return out;
    }

    /** Where a piece of play happens, or null for an event that is always heard. */
    private static World worldOf(Event event) {
        if (event instanceof BlockEvent e) return e.getBlock().getWorld();
        if (event instanceof EntityEvent e) return e.getEntity().getWorld();
        if (event instanceof HangingEvent e) return e.getEntity().getWorld();
        if (event instanceof VehicleEvent e) return e.getVehicle().getWorld();
        boolean play = event instanceof PlayerInteractEvent || event instanceof PlayerInteractEntityEvent || event instanceof PlayerFishEvent
                || event instanceof PlayerItemConsumeEvent || event instanceof PlayerBucketEmptyEvent || event instanceof PlayerBucketFillEvent
                || event instanceof PlayerCommandPreprocessEvent || event instanceof PlayerMoveEvent && !(event instanceof PlayerTeleportEvent);
        return play ? ((PlayerEvent) event).getPlayer().getWorld() : null;
    }
}
