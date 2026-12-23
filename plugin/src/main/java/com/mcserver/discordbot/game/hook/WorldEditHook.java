package com.mcserver.discordbot.game.hook;

import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;

/** The {@code worldedit} module: reads a player's selection. FastAsyncWorldEdit has the same methods. */
final class WorldEditHook extends Hook {

    private final Outside outside;

    WorldEditHook(Plugin plugin, Outside outside) {
        super(plugin, "worldedit", "WorldEdit", "WorldEdit", "FastAsyncWorldEdit");
        this.outside = outside;
    }

    @Override
    protected void attach(Plugin other) throws Exception {
        ClassLoader loader = other.getClass().getClassLoader();
        Class<?> main = Reflect.type(loader, "com.sk89q.worldedit.bukkit.WorldEditPlugin");
        Class<?> session = Reflect.type(loader, "com.sk89q.worldedit.LocalSession");
        Class<?> world = Reflect.type(loader, "com.sk89q.worldedit.world.World");
        Class<?> region = Reflect.type(loader, "com.sk89q.worldedit.regions.Region");
        Class<?> vector = Reflect.type(loader, "com.sk89q.worldedit.math.BlockVector3");
        Method sessionOf = Reflect.method(main, "getSession", Player.class);
        Method defined = Reflect.method(session, "isSelectionDefined", world);
        Method selection = Reflect.method(session, "getSelection", world);
        Method selectedWorld = Reflect.method(session, "getSelectionWorld");
        Method worldName = Reflect.method(world, "getName");
        Method low = Reflect.method(region, "getMinimumPoint");
        Method high = Reflect.method(region, "getMaximumPoint");
        Method[] xyz = {Reflect.either(vector, "x", "getBlockX"), Reflect.either(vector, "y", "getBlockY"), Reflect.either(vector, "z", "getBlockZ")};
        outside.selection = player -> {
            Object s = Reflect.call(sessionOf, other, player);
            Object in = Reflect.call(selectedWorld, s);
            World here = player.getWorld();
            if (in == null || !here.getName().equals(Reflect.call(worldName, in)) || !Boolean.TRUE.equals(Reflect.call(defined, s, in))) return null;
            Object r = Reflect.call(selection, s, in);
            return new Outside.Selection(at(here, Reflect.call(low, r), xyz), at(here, Reflect.call(high, r), xyz));
        };
    }

    private static Location at(World world, Object vector, Method[] xyz) {
        return new Location(world, (Integer) Reflect.call(xyz[0], vector), (Integer) Reflect.call(xyz[1], vector), (Integer) Reflect.call(xyz[2], vector));
    }

    @Override
    protected void detach() {
        outside.selection = null;
    }
}
