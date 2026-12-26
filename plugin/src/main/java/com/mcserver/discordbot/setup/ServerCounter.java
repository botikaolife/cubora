package com.mcserver.discordbot.setup;

import com.mcserver.discordbot.util.EmbedUtil;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.exceptions.ErrorResponseException;
import net.dv8tion.jda.api.requests.ErrorResponse;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.channel.concrete.VoiceChannel;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Shows how the server is: the locked channels under the address (version, and how many are playing or "Offline") and
 * one message that is edited.
 *
 * Discord allows two new names for a channel in ten minutes, so the channel can lag behind after quick restarts; the
 * message never does. A server that crashes keeps the last number, and the message says when it was checked.
 */
public final class ServerCounter {

    static final long PAUSE_MILLIS = TimeUnit.MINUTES.toMillis(10);
    static final String OFFLINE = "🔴 Offline";
    /** Switches the status message, per Discord server. */
    public static final String STATUS_KEY = "status.message";
    static final String STATUS_PLACE = "status.message-place";
    /** The footer of the status message, by which it is found again. */
    static final String MARK = "Cubora live status";
    private static final String RENAMES = "setup.players-renames";
    private static final long REFRESH_MILLIS = TimeUnit.MINUTES.toMillis(4);

    /** @param max the most players the server takes */
    public record Now(int online, int max, String version) { }

    private final Supplier<JDA> jda;
    private final SetupService service;
    private final Predicate<String> on;
    private final Supplier<Now> now;
    private final Consumer<String> warn;
    private final Map<String, String> last = new ConcurrentHashMap<>();
    private final Map<String, Long> edited = new ConcurrentHashMap<>();
    private final Set<String> posting = ConcurrentHashMap.newKeySet();
    private volatile boolean stopped;

    /** @param on whether status boards are on in this Discord server */
    public ServerCounter(Supplier<JDA> jda, SetupService service, Predicate<String> on, Supplier<Now> now, Consumer<String> warn) {
        this.jda = jda;
        this.service = service;
        this.on = on;
        this.now = now;
        this.warn = warn;
    }

    static String playing(int online, int max) {
        return "🟢 Playing: " + online + "/" + max;
    }

    static String version(String version) {
        return "🧩 Version: " + version;
    }

    /**
     * Whether the player count channel may be renamed now. Discord takes two new names in ten minutes. A new number only
     * uses the first, so that "Offline" always has one left; going on or off may use both.
     *
     * @param before when it was renamed lately
     */
    static boolean mayRename(List<Long> before, long now, boolean onOffChange) {
        return before.stream().filter(time -> now - time < PAUSE_MILLIS).count() < (onOffChange ? 2 : 1);
    }

    /** The text of the message that is edited: unlike a channel name, it can change as often as it needs to. */
    static String status(Now current, long seconds) {
        if (current == null) return "🔴 **Offline**\nThe server stopped <t:" + seconds + ":R>.";
        return "🟢 **Online**: " + current.online() + " of " + current.max() + " playing"
                + (current.version() == null || current.version().isBlank() ? "" : "\nMinecraft " + current.version())
                + "\n\nChecked <t:" + seconds + ":R>. If that is long ago, the server is off.";
    }

    /** Timer thread. */
    public synchronized void tick() {
        JDA bot = jda.get();
        if (stopped || bot == null || bot.getStatus() != JDA.Status.CONNECTED) return;
        Now current = null;
        for (Guild guild : bot.getGuilds()) {
            String id = guild.getId();
            if (!service.isConfigured(id) || !on.test(id)) continue;
            if (current == null) current = now.get();
            if (current == null) return;
            try {
                if (current.version() != null) ServerAddress.locked(guild, service, SetupService.VERSION_CHANNEL, version(current.version()), 1);
                players(guild, playing(current.online(), current.max()));
                message(guild, current);
            } catch (RuntimeException e) {
                warn.accept("Could not show the player count in " + guild.getName() + ": " + e.getMessage());
            }
        }
    }

    private void players(Guild guild, String wanted) {
        String id = service.infoChannel(guild.getId(), SetupService.PLAYERS_CHANNEL);
        VoiceChannel channel = id.isBlank() ? null : guild.getVoiceChannelById(id);
        if (id.isBlank()) {
            ServerAddress.locked(guild, service, SetupService.PLAYERS_CHANNEL, wanted, 2);
        } else if (channel != null && !channel.getName().equals(wanted) && guild.getSelfMember().hasPermission(channel, Permission.MANAGE_CHANNEL)) {
            List<Long> before = renames(guild.getId());
            long time = System.currentTimeMillis();
            if (!mayRename(before, time, channel.getName().startsWith("🔴"))) return; // again at the next tick
            remember(guild.getId(), before, time);
            // Never waits in line: a number that is sent minutes late is wrong again.
            channel.getManager().setName(wanted).submit(false).whenComplete((ok, error) -> { });
        }
    }

    /** Kept in the database, because Discord counts them across restarts too. */
    private List<Long> renames(String guildId) {
        List<Long> out = new ArrayList<>();
        long time = System.currentTimeMillis();
        for (String one : service.setting(guildId, RENAMES).split(",")) {
            if (one.matches("\\d{1,18}") && time - Long.parseLong(one) < PAUSE_MILLIS) out.add(Long.parseLong(one));
        }
        return out;
    }

    private void remember(String guildId, List<Long> before, long time) {
        before.add(time);
        service.setSetting(guildId, RENAMES, before.stream().map(String::valueOf).collect(Collectors.joining(",")));
    }

    /** One message in the announcements (or how-to-join) channel that always says how the server is. Posted once; a deleted one stays gone. */
    private CompletableFuture<?> message(Guild guild, Now current) {
        String g = guild.getId();
        if ("false".equals(service.setting(g, STATUS_KEY))) return null;
        String place = service.setting(g, STATUS_PLACE);
        String[] parts = place.split("/");
        String shown = current == null ? "off" : current.toString();
        long time = System.currentTimeMillis();
        if (current != null && parts.length == 2 && shown.equals(last.get(g)) && time - edited.getOrDefault(g, 0L) < REFRESH_MILLIS) return null;
        MessageEmbed embed = EmbedUtil.base().setTimestamp(null).setTitle("Server status").setDescription(status(current, time / 1000)).setFooter(MARK).build();
        if (parts.length == 2) {
            TextChannel channel = guild.getTextChannelById(parts[0]);
            if (channel == null || !channel.canTalk()) return null;
            last.put(g, shown);
            edited.put(g, time);
            return channel.editMessageEmbedsById(parts[1], embed).submit(false).whenComplete((ok, error) -> {
                if (error instanceof ErrorResponseException e && e.getErrorResponse() == ErrorResponse.UNKNOWN_MESSAGE) service.setSetting(g, STATUS_PLACE, "gone");
            });
        }
        var made = service.made(g).items().getOrDefault(SetupContent.JOIN, service.made(g).items().get("announcements"));
        TextChannel channel = made == null ? null : guild.getTextChannelById(made.id());
        if (current == null || !place.isBlank() || channel == null || !channel.canTalk() || !posting.add(g)) return null;
        channel.sendMessageEmbeds(embed).queue(sent -> {
            service.setSetting(g, STATUS_PLACE, channel.getId() + "/" + sent.getId());
            posting.remove(g);
        }, error -> posting.remove(g));
        return null;
    }

    /**
     * The server stops: says so before the bot leaves, and waits a moment for Discord.
     *
     * @param more other requests of the same kind to wait for
     */
    public void offline(List<CompletableFuture<?>> more) {
        stopped = true;
        JDA bot = jda.get();
        if (bot == null || bot.getStatus() != JDA.Status.CONNECTED) return;
        List<CompletableFuture<?>> sent = new ArrayList<>(more);
        for (Guild guild : bot.getGuilds()) {
            try {
                String id = service.infoChannel(guild.getId(), SetupService.PLAYERS_CHANNEL);
                VoiceChannel channel = id.isBlank() ? null : guild.getVoiceChannelById(id);
                if (channel != null) {
                    remember(guild.getId(), renames(guild.getId()), System.currentTimeMillis());
                    // Not queued when Discord says to wait: the bot is gone by then.
                    sent.add(channel.getManager().setName(OFFLINE).submit(false));
                }
                CompletableFuture<?> edit = message(guild, null);
                if (edit != null) sent.add(edit);
            } catch (RuntimeException e) {
                warn.accept("Could not say on Discord that the server stopped: " + e.getMessage());
            }
        }
        try {
            CompletableFuture.allOf(sent.toArray(CompletableFuture[]::new)).get(3, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            warn.accept("Discord did not take \"Offline\" in time: " + e.getMessage());
        }
    }
}
