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

    private ServerCompat() { }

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

    /** The maximum health attribute, which 1.21.2 renamed from {@code generic.max_health}. */
    public static Attribute maxHealth() {
        Attribute renamed = Registry.ATTRIBUTE.get(NamespacedKey.minecraft("max_health"));
        return renamed != null ? renamed : Registry.ATTRIBUTE.get(NamespacedKey.minecraft("generic.max_health"));
    }

    /** A modifier that adds a flat amount, found again by {@link #removeModifier}. */
    @SuppressWarnings({"deprecation", "removal"}) // the UUID constructor is the only one before 1.21
    public static AttributeModifier addition(NamespacedKey key, UUID id, double amount) {
        if (KEYED_MODIFIER != null) {
            try {
                return KEYED_MODIFIER.newInstance(key, amount, AttributeModifier.Operation.ADD_NUMBER);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("Could not create an attribute modifier", e);
            }
        }
        return new AttributeModifier(id, key.getKey(), amount, AttributeModifier.Operation.ADD_NUMBER);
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
