package com.mcserver.discordbot.game.group;

import com.mcserver.discordbot.game.social.SocialModule;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.util.Tasks;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;

/**
 * Private chat of one kind of group (a party, a clan). A message goes through the server's normal chat first, so mutes
 * and the chat filter apply; then it is taken out of public chat and only the group gets it. Because the event is
 * cancelled, neither the public chat format nor the Discord bridge ever sees it.
 *
 * <p>A player can also talk to a group all the time. If they are no longer in one, the message is not sent anywhere:
 * it never falls through to public chat.
 */
public final class GroupChat implements Listener {

    /** Delivers a message on the main thread; false when the player has no such group. */
    public interface Channel {
        boolean say(Player from, String text);
    }

    /** Which group each player talks to all the time. One for all kinds, so the last choice counts. */
    public static final class Focus {
        private final Map<UUID, String> kind = new ConcurrentHashMap<>();
    }

    private final Plugin plugin;
    private final Focus focus;
    private final String kind;
    private final Channel channel;
    private final SocialModule social;
    private final BooleanSupplier notOurs;
    /** Set while {@link #say} sends one message; the chat event then runs on the same thread. */
    private final ThreadLocal<Boolean> once = ThreadLocal.withInitial(() -> false);

    /** @param notOurs true while another command (like /ooc) is speaking through the chat, which must stay public */
    public GroupChat(Plugin plugin, Focus focus, String kind, SocialModule social, BooleanSupplier notOurs, Channel channel) {
        this.plugin = plugin;
        this.focus = focus;
        this.kind = kind;
        this.social = social;
        this.notOurs = notOurs;
        this.channel = channel;
    }

    /** Sends one message to the group. */
    public void say(Player p, String text) {
        String line = text.replaceFirst("^/+", "").strip(); // Player.chat would run a leading slash as a command
        if (line.isEmpty()) return;
        once.set(true);
        try {
            p.chat(line);
        } finally {
            once.set(false);
        }
    }

    /** Switches talking to the group all the time; true when it is on now. */
    public boolean toggle(Player p) {
        if (kind.equals(focus.kind.get(p.getUniqueId()))) {
            focus.kind.remove(p.getUniqueId());
            return false;
        }
        focus.kind.put(p.getUniqueId(), kind);
        return true;
    }

    public void stop() {
        focus.kind.values().removeIf(kind::equals);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        focus.kind.remove(e.getPlayer().getUniqueId(), kind);
    }

    /** After the mute (LOWEST) and the chat filter (LOW), before everything that formats or relays chat. */
    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onChat(AsyncChatEvent e) {
        UUID uuid = e.getPlayer().getUniqueId();
        if (!once.get() && (notOurs.getAsBoolean() || !kind.equals(focus.kind.get(uuid)))) return;
        e.setCancelled(true);
        String text = PlainTextComponentSerializer.plainText().serialize(e.message()).replace('§', ' ').strip();
        Tasks.sync(plugin, () -> {
            Player p = Bukkit.getPlayer(uuid);
            if (p == null || channel.say(p, text)) return;
            focus.kind.remove(uuid, kind);
            Msg.err(p, "You are not in a " + kind + ", so nobody got that message. You talk in public chat again.");
        });
    }

    /** Shows a line to members who do not ignore the speaker, and to staff who read private messages. */
    public void deliver(UUID speaker, String speakerName, Collection<UUID> members, String prefix, String text) {
        String line = prefix + "§f" + speakerName + "§7: §f" + text;
        for (UUID u : members) {
            Player to = Bukkit.getPlayer(u);
            if (to != null && !social.ignores(u, speaker)) Msg.raw(to, line);
        }
        social.spy(members, line);
    }
}
