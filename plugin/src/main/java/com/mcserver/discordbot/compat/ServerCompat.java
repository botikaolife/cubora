package com.mcserver.discordbot.compat;

import net.kyori.adventure.text.Component;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.AreaEffectCloud;
import org.bukkit.entity.LivingEntity;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * Calls whose shape differs between Paper 1.20.1 and the newest release. The plugin compiles against 1.20.1, so
 * anything newer is looked up here by name and falls back to the old call.
 */
public final class ServerCompat {

    // Newer than 1.20.1; null on servers that lack it.
    private static final Method BASE_POTION_TYPE = method(AreaEffectCloud.class, "getBasePotionType");
    // 1.21 and newer identify modifiers by key instead of UUID.
    private static final Constructor<AttributeModifier> KEYED_MODIFIER = keyedModifier();

    // Named after the bed before 1.21.
    private static final Method RESPAWN = method(org.bukkit.entity.Player.class, "getPotentialRespawnLocation");
    private static final Method BED = method(org.bukkit.entity.Player.class, "getPotentialBedLocation");

    // Several resource packs at a time came with Minecraft 1.20.3.
    private static final Method ADD_PACK = method(org.bukkit.entity.Player.class, "addResourcePack", UUID.class, String.class, byte[].class, String.class, boolean.class);
    private static final Method REMOVE_PACK = method(org.bukkit.entity.Player.class, "removeResourcePack", UUID.class);
    private static final Method PACK_ID = method(org.bukkit.event.player.PlayerResourcePackStatusEvent.class, "getID");

    private ServerCompat() { }

    /** The red numbers beside a sidebar's lines: Minecraft 1.20.3 and newer can leave them away. */
    public static void hideNumbers(org.bukkit.scoreboard.Objective objective) {
        try {
            Class<?> format = Class.forName("io.papermc.paper.scoreboard.numbers.NumberFormat");
            objective.getClass().getMethod("numberFormat", format).invoke(objective, format.getMethod("blank").invoke(null));
        } catch (ReflectiveOperationException e) {
            // An older version shows them.
        }
    }

    /**
     * Offers a resource pack next to the one of server.properties. False when this version of Minecraft only takes one
     * and the server already has its own; that one is left alone.
     */
    @SuppressWarnings("deprecation") // text prompts are what both old and new versions have
    public static boolean addPack(org.bukkit.entity.Player player, UUID id, String url, byte[] sha1, String prompt, boolean required) {
        if (ADD_PACK != null) {
            call(ADD_PACK, player, id, url, sha1, prompt, required);
            return true;
        }
        if (!org.bukkit.Bukkit.getResourcePack().isEmpty()) return false;
        player.setResourcePack(url, sha1, prompt, required);
        return true;
    }

    /** Takes a pack of {@link #addPack} away. Older games keep it until they leave. */
    public static void removePack(org.bukkit.entity.Player player, UUID id) {
        if (REMOVE_PACK != null) call(REMOVE_PACK, player, id);
    }

    /** Whether the event is about this pack. Older versions have only one and do not say. */
    public static boolean isPack(org.bukkit.event.player.PlayerResourcePackStatusEvent event, UUID id) {
        return PACK_ID == null || id.equals(call(PACK_ID, event));
    }


    /** Where the player's bed or anchor is, without looking whether it still stands; null without one. */
    public static com.mcserver.discordbot.game.SavedLocation bed(org.bukkit.entity.Player player) {
        Method m = RESPAWN != null ? RESPAWN : BED;
        try {
            org.bukkit.Location at = m == null ? null : (org.bukkit.Location) m.invoke(player);
            return at == null || at.getWorld() == null ? null : com.mcserver.discordbot.game.SavedLocation.of(at);
        } catch (ReflectiveOperationException e) {
            return null;
        }
    }

    /** Puts back what {@link #bed(org.bukkit.entity.Player)} gave. */
    @SuppressWarnings("deprecation") // the new name does not exist on 1.20.1
    public static void bed(org.bukkit.entity.Player player, com.mcserver.discordbot.game.SavedLocation at) {
        player.setBedSpawnLocation(at == null ? null : at.toLocation(), true);
    }

    /** The maximum health attribute. */
    public static Attribute maxHealth() {
        return attribute("max_health");
    }

    /**
     * An attribute by its newest name, such as {@code scale}. Before 1.21.2 the names began with {@code generic.} or
     * {@code player.}. Null when this version of Minecraft does not have it.
     */
    public static Attribute attribute(String name) {
        for (String prefix : new String[] {"", "generic.", "player."}) {
            Attribute found = Registry.ATTRIBUTE.get(NamespacedKey.minecraft(prefix + name));
            if (found != null) return found;
        }
        return null;
    }

    /** A modifier that adds a flat amount, found again by {@link #removeModifier}. */
    public static AttributeModifier addition(NamespacedKey key, UUID id, double amount) {
        return modifier(key, id, amount, AttributeModifier.Operation.ADD_NUMBER);
    }

    /** Like {@link #addition}, with another way of counting. */
    @SuppressWarnings({"deprecation", "removal"}) // the UUID constructor is the only one before 1.21
    public static AttributeModifier modifier(NamespacedKey key, UUID id, double amount, AttributeModifier.Operation how) {
        if (KEYED_MODIFIER != null) {
            try {
                return KEYED_MODIFIER.newInstance(key, amount, how);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("Could not create an attribute modifier", e);
            }
        }
        return new AttributeModifier(id, key.getKey(), amount, how);
    }

    /**
     * Removes what {@link #addition} made. 1.20.1 has no removal by UUID, so the modifier is found by its name, which
     * is the key's own part on 1.21 and newer.
     */
    @SuppressWarnings({"deprecation", "removal"})
    public static void removeModifier(AttributeInstance attribute, NamespacedKey key) {
        for (AttributeModifier modifier : new ArrayList<>(attribute.getModifiers())) {
            if (key.getKey().equals(modifier.getName())) attribute.removeModifier(modifier);
        }
    }

    /** The effects of a lingering cloud's base potion; empty when it has none. Custom effects are not included. */
    @SuppressWarnings({"deprecation", "removal"}) // base potion data is all 1.20.1 has
    public static List<PotionEffectType> baseEffects(AreaEffectCloud cloud) {
        if (BASE_POTION_TYPE == null) {
            PotionEffectType type = cloud.getBasePotionData().getType().getEffectType();
            return type == null ? List.of() : List.of(type);
        }
        Object potion = call(BASE_POTION_TYPE, cloud);
        if (potion == null) return List.of();
        List<PotionEffectType> types = new ArrayList<>();
        for (Object effect : (Collection<?>) call(method(potion.getClass(), "getPotionEffects"), potion)) {
            types.add(((PotionEffect) effect).getType());
        }
        return types;
    }

    /** Makes a figure stand still where mob AI is not enough: the player-like mannequin of 1.21.9 and newer. */
    public static void statue(LivingEntity body) {
        Method immovable = method(body.getClass(), "setImmovable", boolean.class);
        if (immovable != null) call(immovable, body, true);
        Method description = method(body.getClass(), "setDescription", Component.class);
        if (description != null) call(description, body, (Object) null);
    }

    private static Method method(Class<?> owner, String name, Class<?>... parameters) {
        try {
            return owner.getMethod(name, parameters);
        } catch (NoSuchMethodException e) {
            return null;
        }
    }

    private static Constructor<AttributeModifier> keyedModifier() {
        try {
            return AttributeModifier.class.getConstructor(NamespacedKey.class, double.class, AttributeModifier.Operation.class);
        } catch (NoSuchMethodException e) {
            return null;
        }
    }

    private static Object call(Method method, Object target, Object... arguments) {
        if (method == null) throw new IllegalStateException("This Paper version lacks a method Cubora needs");
        try {
            return method.invoke(target, arguments);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Could not call " + method, e);
        }
    }
}
