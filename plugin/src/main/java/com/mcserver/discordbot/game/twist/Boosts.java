package com.mcserver.discordbot.game.twist;

import com.mcserver.discordbot.compat.ServerCompat;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.LivingEntity;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

/**
 * Changes of what a body can do (size, speed, reach). They are never written to the player file, so a crash can't leave
 * someone tiny. Changes that this version of Minecraft does not know are skipped.
 */
final class Boosts {

    private static final NamespacedKey KEY = new NamespacedKey("cubora", "twist");
    private static final UUID ID = UUID.nameUUIDFromBytes("cubora:twist".getBytes(StandardCharsets.UTF_8));
    /** Every attribute a twist may change; {@link #clear} looks at these. */
    private static final List<String> USED = List.of("scale", "block_interaction_range", "entity_interaction_range", "safe_fall_distance", "movement_speed", "jump_strength", "step_height",
            "gravity", "max_health");
    private static final double SAME = 1.0e-6;

    private Boosts() { }

    /** @param share 1 doubles the value, -0.5 halves it */
    static void times(LivingEntity body, String attribute, double share) {
        set(body, attribute, share, AttributeModifier.Operation.MULTIPLY_SCALAR_1);
    }

    static void plus(LivingEntity body, String attribute, double amount) {
        set(body, attribute, amount, AttributeModifier.Operation.ADD_NUMBER);
    }

    private static void set(LivingEntity body, String name, double amount, AttributeModifier.Operation how) {
        if (!USED.contains(name)) throw new IllegalArgumentException(name + " is missing in Boosts.USED, so it would never be undone");
        AttributeInstance on = instance(body, name);
        if (on == null) return;
        for (AttributeModifier m : on.getModifiers()) {
            if (KEY.getKey().equals(m.getName()) && Math.abs(m.getAmount() - amount) < SAME) return;
        }
        ServerCompat.removeModifier(on, KEY);
        on.addTransientModifier(ServerCompat.modifier(KEY, ID, amount, how));
    }

    static void clear(LivingEntity body) {
        for (String name : USED) {
            AttributeInstance on = instance(body, name);
            if (on != null) ServerCompat.removeModifier(on, KEY);
        }
    }

    private static AttributeInstance instance(LivingEntity body, String name) {
        Attribute a = ServerCompat.attribute(name);
        return a == null ? null : body.getAttribute(a);
    }
}
