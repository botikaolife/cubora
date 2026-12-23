package com.mcserver.discordbot.game.gameevent;

import com.mcserver.discordbot.game.SavedLocation;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.util.Places;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Treasures lying around a place; walking up to one finds it. They are shown by entities that are never saved, so
 * neither blocks nor the world file change, and a crash leaves nothing behind.
 */
final class HuntRunner extends Runner {

    private static final int TRIES_PER_TREASURE = 12;
    private static final double REACH = 2.2;

    private final Set<ItemDisplay> treasures = new HashSet<>();
    private final Set<Chunk> kept = new HashSet<>();
    private World world;
    private Location middle;
    private int hiding;
    private boolean stopped;

    HuntRunner(GameEvent event, EventsModule events) {
        super(event, events);
    }

    @Override
    String start() {
        SavedLocation place = Places.read(event.option("place"));
        middle = place == null ? null : place.toLocation();
        if (middle == null) return "its world is not loaded";
        world = middle.getWorld();
        hiding = event.number("count");
        for (int i = 0; i < event.number("count"); i++) hide(TRIES_PER_TREASURE);
        return null;
    }

    /** Looks for a dry spot on the surface. Chunks load in the background, so a far place does not stop the server. */
    private void hide(int tries) {
        if (stopped) return;
        if (tries == 0) {
            hidden();
            return;
        }
        int radius = event.number("radius");
        ThreadLocalRandom random = ThreadLocalRandom.current();
        int x = middle.getBlockX() + random.nextInt(-radius, radius + 1);
        int z = middle.getBlockZ() + random.nextInt(-radius, radius + 1);
        if (!world.getWorldBorder().isInside(new Location(world, x, middle.getY(), z))) {
            hide(tries - 1);
            return;
        }
        world.getChunkAtAsync(x >> 4, z >> 4).thenAccept(chunk -> Bukkit.getScheduler().runTask(events.plugin(), () -> {
            if (stopped) return;
            Block ground = world.getHighestBlockAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES);
            // Under a roof (the Nether) or on the wrong level nobody could reach it.
            if (!ground.getType().isSolid() || ground.getY() >= world.getMaxHeight() - 1 || world.hasCeiling() || !ground.getRelative(0, 1, 0).getType().isAir()) {
                hide(tries - 1);
                return;
            }
            if (kept.add(chunk)) chunk.addPluginChunkTicket(events.plugin());
            ItemDisplay chest = (ItemDisplay) world.spawnEntity(ground.getLocation().add(0.5, 1.5, 0.5), EntityType.ITEM_DISPLAY);
            chest.setPersistent(false);
            chest.setItemStack(new ItemStack(Material.CHEST));
            chest.setGlowing(true);
            treasures.add(chest);
            hidden();
        }));
    }

    private void hidden() {
        if (--hiding > 0) return;
        if (treasures.isEmpty()) {
            events.cancel(event, "there was no place to hide a treasure");
            return;
        }
        events.tellAll(treasures.size() + " treasures are hidden around " + at(middle) + ".");
    }

    @Override
    void quick() {
        if (hiding > 0 || treasures.isEmpty()) return;
        double far = event.number("radius") * 1.5 + 32;
        for (Player p : world.getPlayers()) {
            if (!counts(p) || events.inArena(p)) continue;
            ItemDisplay nearest = null;
            double best = Double.MAX_VALUE;
            for (ItemDisplay t : treasures) {
                double d = t.getLocation().distanceSquared(p.getLocation());
                if (d >= best) continue;
                best = d;
                nearest = t;
            }
            if (nearest == null) return; // the last one was just found
            double blocks = Math.sqrt(best);
            if (blocks <= REACH) find(p, nearest);
            else if (blocks <= far) p.sendActionBar(Component.text("Next treasure: " + Math.round(blocks) + " blocks", NamedTextColor.GOLD));
            if (stopped) return;
        }
    }

    private void find(Player p, ItemDisplay treasure) {
        treasures.remove(treasure);
        treasure.remove();
        event.score(p.getUniqueId(), p.getName(), 1);
        p.playSound(p.getLocation(), "minecraft:entity.player.levelup", 1f, 1.4f);
        Msg.ok(p, "You found a treasure!");
        if (treasures.isEmpty()) events.finish(event, true, "");
        else events.tellAll(p.getName() + " found a treasure. " + treasures.size() + " left.");
    }

    @Override
    boolean owns(Entity entity) {
        return entity instanceof ItemDisplay d && treasures.contains(d);
    }

    @Override
    void stop() {
        stopped = true;
        List<ItemDisplay> left = new ArrayList<>(treasures);
        treasures.clear();
        for (ItemDisplay t : left) t.remove();
        for (Chunk c : kept) c.removePluginChunkTicket(events.plugin());
        kept.clear();
    }
}
