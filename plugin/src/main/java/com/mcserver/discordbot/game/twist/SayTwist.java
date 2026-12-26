package com.mcserver.discordbot.game.twist;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;

import java.util.Locale;

/** Type the name of a block in the chat, and that block is gone around everybody for a few seconds. */
final class SayTwist extends VanishingTwist {

    static final Info INFO = Info.of("say-it", "Say it, it vanishes", "Write a block in the chat, such as stone, and it vanishes around everyone.", "WRITABLE_BOOK", SayTwist::new)
            .how("Type the name of any block, for example stone or oak log. It is gone for 8 seconds.", "Then nobody can do it again for 20 seconds. Watch out for what is under your own feet!");

    private static final int GONE_TICKS = 8 * 20;
    private static final int REST = 20;

    private int wait;

    /** The first block named in a sentence: "no more oak log" means the oak log. Null when there is none. */
    static Material named(String text) {
        String[] words = text.toUpperCase(Locale.ROOT).split("[^A-Z]+");
        for (int length = 3; length > 0; length--) {
            for (int from = 0; from + length <= words.length; from++) {
                Material m = Material.getMaterial(String.join("_", java.util.Arrays.copyOfRange(words, from, from + length)));
                if (m != null && !m.name().endsWith("AIR") && m.isBlock()) return m;
            }
        }
        return null;
    }

    @Override
    protected void second() {
        if (wait > 0) wait--;
    }

    /** Chat comes from every world and on another thread. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onChat(AsyncChatEvent e) {
        Player p = e.getPlayer();
        String text = PlainTextComponentSerializer.plainText().serialize(e.message());
        stage.later(1, () -> say(p, text));
    }

    private void say(Player p, String text) {
        if (wait > 0 || vanisher.active() || !p.isOnline() || !stage.plays(p)) return;
        Material m = named(text);
        if (m == null) return;
        vanisher.vanish(stage.players(), type -> type == m);
        if (!vanisher.active()) return;
        wait = REST;
        stage.tell("§f" + p.getName() + "§7 said §f" + Stage.name(m) + "§7, and it is gone!");
        stage.later(GONE_TICKS, this::back);
    }
}
