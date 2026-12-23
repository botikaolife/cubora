package com.mcserver.discordbot.game.hook;

import com.mcserver.discordbot.api.LandGuard;
import com.mcserver.discordbot.settings.SettingsService;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;

/**
 * The {@code regions} module: keeps claims and random teleports out of WorldGuard regions. Whoever is a member of every
 * region in a chunk may still claim it. Protection itself stays WorldGuard's job.
 */
final class RegionsHook extends Hook {

    private final Outside outside;
    private final SettingsService settings;

    RegionsHook(Plugin plugin, Outside outside, SettingsService settings) {
        super(plugin, "regions", "WorldGuard", "WorldGuard");
        this.outside = outside;
        this.settings = settings;
    }

    @Override
    protected void attach(Plugin other) throws Exception {
        Finder finder = new Finder(other);
        outside.guard(plugin, (player, at, use) -> switch (use) {
            case CLAIM -> !settings.getBoolean("regions.claims") || finder.open(player, at, true);
            case RANDOM_TELEPORT -> !settings.getBoolean("regions.random-teleport") || finder.open(player, at, false);
        });
    }

    @Override
    protected void detach() {
        outside.unguard(plugin);
    }

    private static final class Finder {
        private final Object main;
        private final Method wrap;
        private final Object container;
        private final Method managerOf;
        private final Method adapt;
        private final Method vector;
        private final java.lang.reflect.Constructor<?> box;
        private final Method applicable;
        private final Method count;
        private final Method memberOfAll;

        Finder(Plugin worldGuard) throws ReflectiveOperationException {
            ClassLoader loader = worldGuard.getClass().getClassLoader();
            main = worldGuard;
            Class<?> guard = Reflect.type(loader, "com.sk89q.worldguard.WorldGuard");
            Class<?> platform = Reflect.type(loader, "com.sk89q.worldguard.internal.platform.WorldGuardPlatform");
            Class<?> containers = Reflect.type(loader, "com.sk89q.worldguard.protection.regions.RegionContainer");
            Class<?> manager = Reflect.type(loader, "com.sk89q.worldguard.protection.managers.RegionManager");
            Class<?> region = Reflect.type(loader, "com.sk89q.worldguard.protection.regions.ProtectedRegion");
            Class<?> cuboid = Reflect.type(loader, "com.sk89q.worldguard.protection.regions.ProtectedCuboidRegion");
            Class<?> set = Reflect.type(loader, "com.sk89q.worldguard.protection.ApplicableRegionSet");
            Class<?> person = Reflect.type(loader, "com.sk89q.worldguard.LocalPlayer");
            Class<?> world = Reflect.type(loader, "com.sk89q.worldedit.world.World");
            Class<?> point = Reflect.type(loader, "com.sk89q.worldedit.math.BlockVector3");
            Object platformNow = Reflect.call(Reflect.method(guard, "getPlatform"), Reflect.call(Reflect.method(guard, "getInstance"), null));
            container = Reflect.call(Reflect.method(platform, "getRegionContainer"), platformNow);
            managerOf = Reflect.method(containers, "get", world);
            adapt = Reflect.method(Reflect.type(loader, "com.sk89q.worldedit.bukkit.BukkitAdapter"), "adapt", World.class);
            vector = Reflect.method(point, "at", int.class, int.class, int.class);
            box = cuboid.getConstructor(String.class, boolean.class, point, point);
            applicable = Reflect.method(manager, "getApplicableRegions", region);
            count = Reflect.method(set, "size");
            memberOfAll = Reflect.method(set, "isMemberOfAll", person);
            wrap = Reflect.method(worldGuard.getClass(), "wrapPlayer", Player.class);
        }

        /** True when no region is in the chunk, or with {@code members} when the player belongs to all of them. */
        boolean open(Player player, Location at, boolean members) {
            World w = at.getWorld();
            Object manager = Reflect.call(managerOf, container, Reflect.call(adapt, null, w));
            if (manager == null) return true; // regions are switched off in this world
            Chunk c = at.getChunk();
            int x = c.getX() << 4;
            int z = c.getZ() << 4;
            try {
                Object area = box.newInstance("minecord_look", true, Reflect.call(vector, null, x, w.getMinHeight(), z), Reflect.call(vector, null, x + 15, w.getMaxHeight(), z + 15));
                Object found = Reflect.call(applicable, manager, area);
                return (Integer) Reflect.call(count, found) == 0 || members && Boolean.TRUE.equals(Reflect.call(memberOfAll, found, Reflect.call(wrap, main, player)));
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
        }
    }
}
