package com.mcserver.discordbot.bridge;

import com.mcserver.discordbot.settings.ModuleLifecycle;
import com.mcserver.discordbot.util.SettingsStore;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.Role;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.requests.restaction.ChannelAction;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.Logger;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * The console of the server in a Discord channel that nobody can write in, for staff or for everyone. Every line goes
 * through {@link ConsoleScrubber}. Nothing is read back: the channel cannot run commands. Lines are posted together,
 * silently and without mentions.
 *
 * The listener on the console lives with the bridge module; {@link #tick} posts on a timer.
 */
public final class ConsoleChannel implements ModuleLifecycle {

    public static final String SETTING = "bridge.console";
    public static final String ABOUT = "off, staff or everyone (recommended). Players' chat and commands become visible there.";
    /** The channel of one Discord server, and for whom its rights were set. */
    public static final String CHANNEL_KEY = "console.channel-id";
    static final String MADE_FOR = "console.made-for";
    private static final String NAME = "console";
    /** Messages in one tick; Discord takes five in five seconds in one channel. */
    private static final int PER_TICK = 2;
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault());

    /** Who may see it. */
    enum Mode {
        OFF, STAFF, EVERYONE;

        static Mode of(String value) {
            for (Mode mode : values()) if (mode.name().equalsIgnoreCase(value == null ? "" : value.strip())) return mode;
            return OFF;
        }
    }

    private static final EnumSet<Permission> WRITING = EnumSet.of(Permission.MESSAGE_SEND, Permission.MESSAGE_SEND_IN_THREADS,
            Permission.CREATE_PUBLIC_THREADS, Permission.CREATE_PRIVATE_THREADS, Permission.MESSAGE_ADD_REACTION, Permission.USE_APPLICATION_COMMANDS);
    private static final EnumSet<Permission> OWN = EnumSet.of(Permission.VIEW_CHANNEL, Permission.MESSAGE_SEND, Permission.MESSAGE_HISTORY);

    private final Supplier<JDA> jda;
    private final Supplier<String> setting;
    private final SettingsStore settings;
    private final Function<String, List<String>> staffRoles;
    private final Function<String, String> staffCategory;
    private final List<String> secrets;
    private final Consumer<String> warn;
    private final ConsoleBuffer buffer = new ConsoleBuffer();
    private final Map<String, String> warned = new ConcurrentHashMap<>();
    private volatile Mode mode = Mode.OFF;
    private AbstractAppender appender;

    /**
     * @param staffCategory the category /setup made for staff there, or blank
     * @param setting    the value of {@link #SETTING}, read at every tick
     * @param staffRoles the staff roles of one Discord server
     * @param secrets    values that are never shown, such as the bot token
     */
    public ConsoleChannel(Supplier<JDA> jda, Supplier<String> setting, SettingsStore settings, Function<String, List<String>> staffRoles,
                          Function<String, String> staffCategory, List<String> secrets, Consumer<String> warn) {
        this.jda = jda;
        this.setting = setting;
        this.settings = settings;
        this.staffRoles = staffRoles;
        this.staffCategory = staffCategory;
        this.secrets = secrets;
        this.warn = warn;
    }

    @Override
    public synchronized void enable() {
        if (appender != null) return;
        mode = Mode.of(setting.get());
        appender = new AbstractAppender("CuboraConsole", null, null, true, Property.EMPTY_ARRAY) {
            @Override public void append(LogEvent event) {
                if (mode != Mode.OFF) collect(event);
            }
        };
        appender.start();
        ((Logger) LogManager.getRootLogger()).addAppender(appender);
    }

    @Override
    public synchronized void disable() {
        if (appender == null) return;
        ((Logger) LogManager.getRootLogger()).removeAppender(appender);
        appender.stop();
        appender = null;
        buffer.clear();
    }

    /** Called from any thread, also while it logs: keep it cheap and never log from here. */
    private void collect(LogEvent event) {
        if (!event.getLevel().isMoreSpecificThan(org.apache.logging.log4j.Level.INFO)) return;
        String text = event.getMessage() == null ? "" : event.getMessage().getFormattedMessage();
        if (event.getThrown() != null) {
            StringWriter trace = new StringWriter();
            event.getThrown().printStackTrace(new PrintWriter(trace));
            text += "\n" + trace;
        }
        if (text.isBlank()) return;
        String level = event.getLevel().name();
        buffer.add("[" + TIME.format(Instant.ofEpochMilli(event.getTimeMillis())) + " " + level + "] " + ConsoleScrubber.scrub(text, secrets));
    }

    /** Timer thread. */
    public void tick() {
        mode = Mode.of(setting.get());
        if (mode == Mode.OFF) {
            buffer.clear();
            warned.clear();
            return;
        }
        List<TextChannel> channels = channels();
        if (channels.isEmpty()) return;
        for (int i = 0; i < PER_TICK; i++) {
            String message = buffer.take();
            if (message == null) return;
            for (TextChannel channel : channels) send(channel, message);
        }
    }

    /** Before the bot leaves: what is still waiting, or the last part of it. */
    public void flush() {
        if (mode == Mode.OFF) return;
        List<TextChannel> channels = channels();
        List<CompletableFuture<?>> sent = new ArrayList<>();
        for (int i = 0; i < PER_TICK; i++) {
            String message = buffer.take();
            if (message == null) break;
            for (TextChannel channel : channels) sent.add(send(channel, message));
        }
        try {
            CompletableFuture.allOf(sent.toArray(CompletableFuture[]::new)).get(2, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception ignored) {
            // The server stops either way.
        }
    }

    private static CompletableFuture<?> send(TextChannel channel, String message) {
        try {
            return channel.sendMessage(message).setAllowedMentions(EnumSet.noneOf(Message.MentionType.class)).setSuppressedNotifications(true).submit();
        } catch (RuntimeException e) {
            return CompletableFuture.completedFuture(null);
        }
    }

    private List<TextChannel> channels() {
        JDA bot = jda.get();
        List<TextChannel> out = new ArrayList<>();
        if (bot == null || bot.getStatus() != JDA.Status.CONNECTED) return out;
        for (Guild guild : bot.getGuilds()) {
            TextChannel channel = channel(guild, mode);
            if (channel != null) out.add(channel);
        }
        return out;
    }

    /** The channel of this Discord server with the right rights, or null when it can't be had. */
    private TextChannel channel(Guild guild, Mode wanted) {
        String g = guild.getId();
        String id = settings.get(g, CHANNEL_KEY, "");
        String madeFor = settings.get(g, MADE_FOR, "");
        TextChannel channel = id.isBlank() ? null : guild.getTextChannelById(id);
        if (channel == null) {
            // One made by another server with the same bot is used again.
            channel = guild.getTextChannelsByName(NAME, true).stream()
                    .filter(c -> c.getPermissionOverride(guild.getSelfMember()) != null).findFirst().orElse(null);
        }
        if (channel != null && madeFor.equals(wanted.name()) && safe(guild, channel, wanted)) {
            warned.remove(g);
            if (!channel.getId().equals(id)) settings.set(g, CHANNEL_KEY, channel.getId());
            return channel.canTalk() ? channel : null;
        }
        // An admin deleted it: it comes back when the setting is changed, not by itself.
        if (channel == null && !id.isBlank() && madeFor.equals(wanted.name())) return null;
        // Asked once until it works: a refusal would otherwise repeat every two seconds.
        if (wanted.name().equals(warned.put(g, wanted.name()))) return null;
        try {
            set(guild, channel, wanted);
        } catch (RuntimeException first) {
            try {
                // Where the rights for everyone can't be set, staff only.
                if (wanted != Mode.EVERYONE) throw first;
                set(guild, channel, Mode.STAFF);
                // Remembered as asked for, so that it is not tried again and again.
                settings.set(g, MADE_FOR, wanted.name());
                warn.accept("The console channel in " + guild.getName() + " is for staff only, because the bot could not set the rights for everyone: " + first.getMessage());
            } catch (RuntimeException e) {
                warn.accept("No console channel in " + guild.getName() + ": the bot could not set who may read and write it (" + e.getMessage()
                        + "). Give its role Administrator, then choose the setting again.");
            }
        }
        // The new rights are known here a moment later; the next tick checks them before anything is posted.
        return null;
    }

    /** Never post where a member could write, or, for staff, where everyone could read. */
    private static boolean safe(Guild guild, TextChannel channel, Mode wanted) {
        Role everyone = guild.getPublicRole();
        return wanted == Mode.STAFF ? !everyone.hasPermission(channel, Permission.VIEW_CHANNEL) : !everyone.hasPermission(channel, Permission.MESSAGE_SEND);
    }

    /** Makes the channel, or sets the rights of the one that is there. Blocking, for the timer thread. */
    private void set(Guild guild, TextChannel channel, Mode wanted) {
        EnumSet<Permission> denied = EnumSet.copyOf(WRITING);
        EnumSet<Permission> allowed = EnumSet.noneOf(Permission.class);
        (wanted == Mode.STAFF ? denied : allowed).add(Permission.VIEW_CHANNEL);
        List<Role> staff = staffRoles.apply(guild.getId()).stream().map(guild::getRoleById).filter(java.util.Objects::nonNull).toList();
        EnumSet<Permission> read = EnumSet.of(Permission.VIEW_CHANNEL, Permission.MESSAGE_HISTORY);
        if (channel == null) {
            ChannelAction<TextChannel> action = guild.createTextChannel(NAME)
                    .setTopic("The console of the Minecraft server. Read only.")
                    .addPermissionOverride(guild.getSelfMember(), OWN, null)
                    .addPermissionOverride(guild.getPublicRole(), allowed, denied);
            for (Role role : staff) action.addPermissionOverride(role, read, null);
            var category = wanted == Mode.STAFF && !staffCategory.apply(guild.getId()).isBlank() ? guild.getCategoryById(staffCategory.apply(guild.getId())) : null;
            if (category != null) action.setParent(category);
            channel = action.complete();
        } else {
            channel.upsertPermissionOverride(guild.getSelfMember()).setAllowed(OWN).complete();
            channel.upsertPermissionOverride(guild.getPublicRole()).setAllowed(allowed).setDenied(denied).complete();
            for (Role role : staff) channel.upsertPermissionOverride(role).setAllowed(read).complete();
        }
        settings.set(guild.getId(), CHANNEL_KEY, channel.getId());
        settings.set(guild.getId(), MADE_FOR, wanted.name());
    }
}
