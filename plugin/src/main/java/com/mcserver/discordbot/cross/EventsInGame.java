package com.mcserver.discordbot.cross;

import com.mcserver.discordbot.game.util.Durations;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.util.Tasks;
import com.mcserver.discordbot.guild.events.EventCommand;
import com.mcserver.discordbot.guild.events.EventStore;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * The {@code eventsync} module: {@code /events} in Minecraft shows the Discord events a linked player can see, takes
 * their answer and updates the card on Discord. Players who are going are reminded in game.
 */
public final class EventsInGame implements CommandExecutor, TabCompleter {

    private final CrossContext ctx;
    private final EventStore store;
    private final EventCommand discord;

    public EventsInGame(CrossContext ctx, EventCommand discord) {
        this.ctx = ctx;
        this.store = new EventStore(ctx.db);
        this.discord = discord;
    }

    static EventStore.Answer answer(String word) {
        return switch (word.toLowerCase(Locale.ROOT)) {
            case "going", "yes" -> EventStore.Answer.GOING;
            case "maybe" -> EventStore.Answer.MAYBE;
            case "no", "notgoing" -> EventStore.Answer.NO;
            default -> null;
        };
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            Msg.err(sender, "Only players can answer events. Staff manage them with /event on Discord.");
            return true;
        }
        EventStore.Answer answer = args.length == 2 ? answer(args[0]) : null;
        if (args.length != 0 && (answer == null || !args[1].matches("#?\\d{1,9}"))) {
            Msg.info(sender, "Usage: /events, or /events <going|maybe|no> <number>");
            return true;
        }
        if (answer != null && !ctx.setting("eventsync.answers")) {
            Msg.err(sender, "Please answer on Discord; answering in game is switched off.");
            return true;
        }
        long id = answer == null ? 0 : Long.parseLong(args[1].replace("#", ""));
        UUID uuid = player.getUniqueId();
        ctx.run(() -> {
            List<String> lines;
            try {
                lines = answer == null ? list(uuid) : List.of(rsvp(uuid, id, answer));
            } catch (RuntimeException e) {
                ctx.warn.accept("/events failed: " + e);
                lines = List.of("Events can't be read right now. Try again later.");
            }
            List<String> out = lines;
            Tasks.sync(ctx.plugin, () -> {
                if (player.isOnline()) for (String line : out) Msg.info(player, line);
            });
        });
        return true;
    }

    private List<String> list(UUID uuid) {
        String discordId = ctx.links.getDiscordId(uuid);
        if (discordId == null) return List.of("Link your Discord account with /link to see events.");
        JDA jda = ctx.connected();
        if (jda == null) return List.of("Discord is not reachable right now.");
        long now = CrossContext.now();
        List<String> lines = new ArrayList<>();
        for (Guild guild : jda.getGuilds()) {
            for (EventStore.Event e : store.upcoming(guild.getId(), now)) {
                if (!visible(jda, e, discordId)) continue;
                EventStore.Answer mine = mine(e.id(), discordId);
                lines.add("#" + e.id() + " " + e.title() + " - in " + Durations.format(e.startsAt() - now) + ", "
                        + store.counts(e.id()).get(EventStore.Answer.GOING) + " going"
                        + (mine == null ? "" : " (you: " + mine.name().toLowerCase(Locale.ROOT) + ")"));
            }
        }
        if (lines.isEmpty()) return List.of("No events are planned.");
        lines.add("Answer with /events going|maybe|no <number>.");
        return lines;
    }

    private EventStore.Answer mine(long eventId, String discordId) {
        for (EventStore.Answer a : EventStore.Answer.values()) if (store.withAnswer(eventId, a).contains(discordId)) return a;
        return null;
    }

    private String rsvp(UUID uuid, long id, EventStore.Answer answer) {
        String discordId = ctx.links.getDiscordId(uuid);
        if (discordId == null) return "Link your Discord account with /link to answer events.";
        JDA jda = ctx.connected();
        if (jda == null) return "Discord is not reachable right now.";
        EventStore.Event e = store.find(id);
        if (e == null || !e.scheduled() || e.startsAt() <= CrossContext.now() || !visible(jda, e, discordId)) return "There is no upcoming event with that number.";
        store.rsvp(id, discordId, answer);
        discord.refresh(id);
        ctx.discordAudit.record(e.guildId(), discordId, "event.rsvp", "#" + id, answer.name() + " from Minecraft");
        return "Saved for " + e.title() + ": " + (answer == EventStore.Answer.GOING ? "going" : answer == EventStore.Answer.MAYBE ? "maybe" : "not going") + ".";
    }

    /** Only events of servers the player is in, in a channel they can see. */
    private boolean visible(JDA jda, EventStore.Event e, String discordId) {
        if (!ctx.modules.isOn(e.guildId(), "events") || !ctx.modules.allowedIn(e.guildId(), CrossModules.EVENTSYNC)) return false;
        Guild guild = jda.getGuildById(e.guildId());
        TextChannel channel = guild == null ? null : guild.getTextChannelById(e.channelId());
        if (channel == null) return false;
        Member member = CrossContext.member(guild, discordId).member();
        return member != null && member.hasPermission(channel, Permission.VIEW_CHANNEL);
    }

    /** Timer task, once a minute: tells players who are going and online, once per event. */
    public void tick() {
        long lead = ctx.game.settings().getInt("eventsync.reminder-minutes") * 60;
        if (lead <= 0) return;
        long now = CrossContext.now();
        for (EventStore.Event e : store.startingBetween(now, now + lead)) {
            if (!ctx.modules.isOn(e.guildId(), "events")) continue;
            // The window moves by a minute each run; an event is told once, when it enters the window.
            if (!reminded.add(e.id())) continue;
            List<UUID> players = new ArrayList<>();
            for (String discordId : store.withAnswer(e.id(), EventStore.Answer.GOING)) {
                UUID uuid = ctx.links.getUuidByDiscordId(discordId);
                if (uuid != null) players.add(uuid);
            }
            Tasks.sync(ctx.plugin, () -> {
                for (UUID uuid : players) {
                    Player p = Bukkit.getPlayer(uuid);
                    if (p != null) Msg.info(p, "Event reminder: " + e.title() + " starts in " + Durations.format(Math.max(1, e.startsAt() - now)) + ".");
                }
            });
        }
    }

    private final java.util.Set<Long> reminded = java.util.concurrent.ConcurrentHashMap.newKeySet();

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length != 1) return List.of();
        return List.of("going", "maybe", "no").stream().filter(s -> s.startsWith(args[0].toLowerCase(Locale.ROOT))).toList();
    }
}
