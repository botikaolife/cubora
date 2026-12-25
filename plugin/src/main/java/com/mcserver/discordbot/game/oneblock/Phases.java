package com.mcserver.discordbot.game.oneblock;

import org.bukkit.Material;
import org.bukkit.entity.EntityType;

import java.util.List;
import java.util.random.RandomGenerator;

import static org.bukkit.Material.*;

/** What the one block turns into, and what comes with it, by how often it was broken. Pure. */
final class Phases {

    /** @param from broken blocks at which the phase begins; a block listed twice comes twice as often */
    record Phase(String name, int from, List<Material> blocks, List<EntityType> mobs, List<Material> loot) { }

    /** Sand and gravel would fall into the void, so they only come out of chests. */
    static final List<Phase> ALL = List.of(
            new Phase("Plains", 0,
                    List.of(GRASS_BLOCK, GRASS_BLOCK, GRASS_BLOCK, DIRT, DIRT, OAK_LOG, OAK_LOG, OAK_LOG, BIRCH_LOG, CLAY),
                    List.of(EntityType.COW, EntityType.PIG, EntityType.SHEEP, EntityType.CHICKEN),
                    List.of(OAK_SAPLING, WHEAT_SEEDS, APPLE, BREAD, BONE_MEAL, SUGAR_CANE)),
            new Phase("Underground", 100,
                    List.of(STONE, STONE, STONE, COBBLESTONE, ANDESITE, COAL_ORE, COAL_ORE, IRON_ORE, COPPER_ORE, DIRT, OAK_LOG),
                    List.of(EntityType.ZOMBIE, EntityType.SPIDER, EntityType.SHEEP),
                    List.of(TORCH, COAL, IRON_INGOT, GRAVEL, BUCKET, BREAD)),
            new Phase("Snow", 250,
                    List.of(SNOW_BLOCK, SNOW_BLOCK, PACKED_ICE, SPRUCE_LOG, SPRUCE_LOG, STONE, IRON_ORE, COAL_ORE, DIRT),
                    List.of(EntityType.RABBIT, EntityType.WOLF, EntityType.STRAY),
                    List.of(SPRUCE_SAPLING, SWEET_BERRIES, WATER_BUCKET, IRON_INGOT)),
            new Phase("Desert", 400,
                    List.of(SANDSTONE, SANDSTONE, RED_SANDSTONE, TERRACOTTA, IRON_ORE, GOLD_ORE, COPPER_ORE, OAK_LOG),
                    List.of(EntityType.HUSK, EntityType.RABBIT, EntityType.SKELETON),
                    List.of(SAND, CACTUS, GOLD_INGOT, LAVA_BUCKET, MELON_SEEDS)),
            new Phase("Jungle", 550,
                    List.of(MOSS_BLOCK, JUNGLE_LOG, JUNGLE_LOG, GRASS_BLOCK, STONE, DIAMOND_ORE, EMERALD_ORE, LAPIS_ORE, REDSTONE_ORE, MELON),
                    List.of(EntityType.CHICKEN, EntityType.PARROT, EntityType.CREEPER, EntityType.SPIDER),
                    List.of(JUNGLE_SAPLING, COCOA_BEANS, BAMBOO, DIAMOND, PUMPKIN_SEEDS)),
            new Phase("Nether", 700,
                    List.of(NETHERRACK, NETHERRACK, BASALT, BLACKSTONE, SOUL_SOIL, NETHER_QUARTZ_ORE, NETHER_GOLD_ORE, GLOWSTONE, OBSIDIAN, CRIMSON_STEM, WARPED_STEM),
                    List.of(EntityType.BLAZE, EntityType.MAGMA_CUBE, EntityType.SKELETON),
                    List.of(NETHER_WART, BLAZE_ROD, ENDER_PEARL, OBSIDIAN, SOUL_SAND)),
            new Phase("The End", 850,
                    List.of(END_STONE, END_STONE, END_STONE, PURPUR_BLOCK, OBSIDIAN, DIAMOND_ORE, ANCIENT_DEBRIS),
                    List.of(EntityType.ENDERMAN, EntityType.ENDERMITE),
                    List.of(ENDER_PEARL, ENDER_EYE, DIAMOND, ENDER_CHEST)),
            new Phase("Everything", 1000,
                    List.of(GRASS_BLOCK, OAK_LOG, STONE, IRON_ORE, GOLD_ORE, DIAMOND_ORE, COAL_ORE, NETHERRACK, END_STONE, SNOW_BLOCK, JUNGLE_LOG, ANCIENT_DEBRIS),
                    List.of(EntityType.COW, EntityType.SHEEP, EntityType.ZOMBIE, EntityType.CREEPER, EntityType.ENDERMAN),
                    List.of(DIAMOND, GOLDEN_APPLE, ENDER_EYE, SAND, GRAVEL, TOTEM_OF_UNDYING)));

    private static final int CHEST_IN = 60;
    private static final int MOB_IN = 30;

    private Phases() { }

    /** How far along a block is that was broken so often, when every phase takes {@code percent} of its usual time. */
    static int scaled(int broken, int percent) {
        return (int) Math.min(Integer.MAX_VALUE, broken * 100L / percent);
    }

    /** How often a block has to be broken until a phase begins, the reverse of {@link #scaled}. */
    static int breaks(Phase phase, int percent) {
        return (int) ((phase.from() * (long) percent + 99) / 100);
    }

    static Phase at(int broken) {
        Phase now = ALL.get(0);
        for (Phase p : ALL) if (broken >= p.from()) now = p;
        return now;
    }

    /** The phase after this one, or null. */
    static Phase next(int broken) {
        for (Phase p : ALL) if (p.from() > broken) return p;
        return null;
    }

    /** The first block of each phase is its first, so the start is always grass. */
    static Material block(int broken, RandomGenerator chance) {
        Phase p = at(broken);
        if (broken == p.from()) return p.blocks().get(0);
        if (chance.nextInt(CHEST_IN) == 0) return CHEST;
        return p.blocks().get(chance.nextInt(p.blocks().size()));
    }

    /** A creature that appears with this block, or null. */
    static EntityType mob(int broken, RandomGenerator chance) {
        if (broken < 10 || chance.nextInt(MOB_IN) != 0) return null;
        List<EntityType> mobs = at(broken).mobs();
        return mobs.get(chance.nextInt(mobs.size()));
    }
}
