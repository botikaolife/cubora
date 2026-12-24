package com.mcserver.discordbot.game.mode;

import com.mcserver.discordbot.compat.ServerCompat;
import org.bukkit.GameMode;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.util.io.BukkitObjectInputStream;
import org.bukkit.util.io.BukkitObjectOutputStream;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;

/**
 * What a player carries and how they are, set aside while they play somewhere with other items (the creative plot
 * world, an arena). Main thread only.
 */
public record KeptState(ItemStack[] items, int level, float exp, int food, float saturation, double health, GameMode mode, List<PotionEffect> effects) {

    public static KeptState of(Player p) {
        com.mcserver.discordbot.game.troll.HiddenItems.giveBack(p); // items a prank has out of sight belong to them
        ItemStack[] contents = p.getInventory().getContents();
        ItemStack[] copy = new ItemStack[contents.length];
        for (int i = 0; i < contents.length; i++) copy[i] = contents[i] == null ? null : contents[i].clone();
        return new KeptState(copy, p.getLevel(), p.getExp(), p.getFoodLevel(), p.getSaturation(), p.getHealth(), p.getGameMode(), new ArrayList<>(p.getActivePotionEffects()));
    }

    /** True while the player still carries exactly these items. */
    public boolean sameItems(Player p) {
        return Arrays.equals(items, p.getInventory().getContents());
    }

    /** Replaces everything the player has now with this state. */
    public void restore(Player p) {
        p.closeInventory();
        clear(p);
        p.getInventory().setContents(items);
        p.setGameMode(mode);
        p.setLevel(level);
        p.setExp(exp);
        p.setFoodLevel(food);
        p.setSaturation(saturation);
        AttributeInstance max = p.getAttribute(ServerCompat.maxHealth());
        if (!p.isDead()) p.setHealth(Math.max(1, Math.min(health, max == null ? 20 : max.getValue())));
        p.addPotionEffects(effects);
    }

    public static void clear(Player p) {
        p.getInventory().clear();
        p.setItemOnCursor(null);
        p.setLevel(0);
        p.setExp(0);
        for (PotionEffect e : new ArrayList<>(p.getActivePotionEffects())) p.removePotionEffect(e.getType());
    }

    public String encode() throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (BukkitObjectOutputStream out = new BukkitObjectOutputStream(bytes)) {
            out.writeInt(items.length);
            for (ItemStack i : items) out.writeObject(i);
            out.writeInt(level);
            out.writeFloat(exp);
            out.writeInt(food);
            out.writeFloat(saturation);
            out.writeDouble(health);
            out.writeUTF(mode.name());
            out.writeInt(effects.size());
            for (PotionEffect e : effects) out.writeObject(e);
        }
        return Base64.getEncoder().encodeToString(bytes.toByteArray());
    }

    public static KeptState decode(String data) throws IOException, ClassNotFoundException {
        try (BukkitObjectInputStream in = new BukkitObjectInputStream(new ByteArrayInputStream(Base64.getDecoder().decode(data)))) {
            ItemStack[] items = new ItemStack[in.readInt()];
            for (int i = 0; i < items.length; i++) items[i] = (ItemStack) in.readObject();
            int level = in.readInt();
            float exp = in.readFloat();
            int food = in.readInt();
            float saturation = in.readFloat();
            double health = in.readDouble();
            GameMode mode = GameMode.valueOf(in.readUTF());
            List<PotionEffect> effects = new ArrayList<>();
            for (int n = in.readInt(); n > 0; n--) effects.add((PotionEffect) in.readObject());
            return new KeptState(items, level, exp, food, saturation, health, mode, effects);
        }
    }
}
