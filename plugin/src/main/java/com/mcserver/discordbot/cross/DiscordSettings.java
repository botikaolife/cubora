package com.mcserver.discordbot.cross;

import com.mcserver.discordbot.automod.AutoModStore;
import com.mcserver.discordbot.bridge.ChatBridge;
import com.mcserver.discordbot.guild.GuildModules;
import com.mcserver.discordbot.guild.RoleSafety;
import com.mcserver.discordbot.settings.ModuleManager;
import com.mcserver.discordbot.setup.SetupRemote;
import com.mcserver.discordbot.setup.SetupRunner;
import com.mcserver.discordbot.setup.SetupService;
import com.mcserver.discordbot.util.SettingsStore;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Role;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.utils.data.DataArray;
import net.dv8tion.jda.api.utils.data.DataObject;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Reads and writes {@link GuildOptions} for the launcher and the game, into the same places as the bot's own commands
 * and with the same checks. Reads and writes the database, so never call it on the main thread, except
 * {@link #servers()} and {@link #groups()}.
 */
public final class DiscordSettings {

    /** A Discord server the bot is in. */
    public record Server(String id, String name) { }

    /** Something to choose: a channel, a category or a role. */
    public record Choice(String id, String name) { }

    private final CrossContext ctx;
    private final SettingsStore store;
    private final ChatBridge bridge;
    private final AutoModStore autoMod;
    private final FeedStore feeds;
    private final Runnable resync;
    private final SetupRemote setup;

    /** @param resync brings Discord's list of commands in line after a feature was switched for one server */
    public DiscordSettings(CrossContext ctx, SettingsStore store, ChatBridge bridge, AutoModStore autoMod, Runnable resync, SetupRunner setup) {
        this.setup = new SetupRemote(setup);
        this.ctx = ctx;
        this.store = store;
        this.bridge = bridge;
        this.autoMod = autoMod;
        this.feeds = new FeedStore(ctx.db);
        this.resync = resync;
    }

    /** The Discord servers of the bot, or null while it is not connected. */
    public List<Server> servers() {
        JDA jda = ctx.connected();
        return jda == null ? null : jda.getGuilds().stream().map(g -> new Server(g.getId(), g.getName())).toList();
    }

    public List<GuildOptions.Group> groups() {
        return GuildOptions.groups(ctx.game.settings().registry(), ctx.modules.modules());
    }

    /** False when the feature behind a group is off for the whole Minecraft server, so its settings do nothing now. */
    public boolean running(GuildOptions.Group group) {
        return group.module() == null || ctx.running(group.module());
    }

    /** The value of every setting by its key, or null when the bot is not in that Discord server. */
    public Map<String, String> values(String guildId) {
        Guild guild = guild(guildId);
        if (guild == null) return null;
        Map<String, String> routes = new HashMap<>();
        for (FeedStore.Route r : feeds.routes()) if (r.guildId().equals(guildId)) routes.put(GuildOptions.FEED + r.kind().name(), r.channelId());
        Map<String, String> out = new HashMap<>();
        for (GuildOptions.Group g : groups()) {
            for (GuildOptions.Option o : g.options()) {
                String key = o.key();
                String stored;
                if (key.equals(ChatBridge.SETTING_KEY)) stored = bridge.channelIn(guild);
                else if (key.startsWith(GuildOptions.FEED)) stored = routes.get(key);
                else if (global(key)) stored = ctx.game.settings().get(key);
                else stored = store.get(guildId, key);
                out.put(key, GuildOptions.shown(o, stored));
            }
        }
        return out;
    }

    /** What can be chosen for this setting now, sorted as on Discord. Without what the bot could not use. */
    public List<Choice> choices(String guildId, GuildOptions.Option o) {
        Guild guild = guild(guildId);
        if (guild == null) return List.of();
        return switch (o.type()) {
            case CHANNEL, CHANNELS -> guild.getTextChannels().stream().filter(c -> problem(guild, o, c.getId()) == null).map(c -> new Choice(c.getId(), "#" + c.getName())).toList();
            case CATEGORY -> guild.getCategories().stream().map(c -> new Choice(c.getId(), c.getName())).toList();
            case ROLE, ROLES -> guild.getRoles().stream().filter(r -> problem(guild, o, r.getId()) == null).map(r -> new Choice(r.getId(), r.getName())).toList();
            default -> List.of();
        };
    }

    /** The name of a chosen channel, category or role. */
    public String name(String guildId, String id) {
        Guild guild = guild(guildId);
        if (guild == null) return id;
        if (guild.getTextChannelById(id) != null) return "#" + guild.getTextChannelById(id).getName();
        if (guild.getCategoryById(id) != null) return guild.getCategoryById(id).getName();
        Role role = guild.getRoleById(id);
        return role != null ? role.getName() : "(deleted)";
    }

    /**
     * Checks and stores one value; an empty one goes back to the default.
     *
     * @param player who did it in the game, or null for the console
     */
    public ModuleManager.Result set(String guildId, String key, String text, UUID player, String actor) {
        Guild guild = guild(guildId);
        if (guild == null) return fail("The bot is not connected to that Discord server.");
        GuildOptions.Option o = groups().stream().flatMap(g -> g.options().stream()).filter(one -> one.key().equals(key)).findFirst().orElse(null);
        if (o == null) return fail("There is no Discord setting called " + key + ".");
        GuildOptions.Read read = GuildOptions.read(o, text);
        if (read.problem() != null) return fail(read.problem());
        String value = read.value();
        if (!value.isEmpty() && isPlace(o)) {
            for (String id : value.split(",")) {
                String problem = problem(guild, o, id);
                if (problem != null) return fail(problem);
            }
        }
        if (key.equals(SetupService.ADDRESS_KEY)) return setup.address(guild, value, actor(guild, player));
        if (!global(key)) write(guild, o, value);
        else if (value.isEmpty()) ctx.game.settings().reset(key);
        else ctx.game.settings().set(key, value, actor);
        String what = o.type() == GuildOptions.Type.TEXT ? "changed" : value.isEmpty() ? "default" : value;
        ctx.discordAudit.record(guildId, actor(guild, player), "settings", key, what + " (" + actor + ", outside Discord)");
        ctx.game.audit().record(actor, "discord.set", key, what);
        return new ModuleManager.Result(true, o.type() == GuildOptions.Type.TEXT ? o.name() + (value.isEmpty() ? " is back to the default." : " is saved.")
                : o.name() + ": " + describe(guildId, o, GuildOptions.shown(o, value)) + ".");
    }

    /** The Discord account of a player, or the bot itself for the console and for someone who is not linked. */
    private String actor(Guild guild, UUID player) {
        String by = player == null ? null : ctx.links.getDiscordId(player);
        return by != null ? by : guild.getSelfMember().getId();
    }

    // ---- building the Discord server, from outside Discord

    /** The questions of /setup and what a build would do, or null when the bot is not in that Discord server. */
    public DataObject setup(String guildId, String answers) {
        Guild guild = guild(guildId);
        return guild == null ? null : setup.json(guild, answers);
    }

    public ModuleManager.Result build(String guildId, String answers, List<String> delete, UUID player, String actor) {
        Guild guild = guild(guildId);
        if (guild == null) return fail("The bot is not connected to that Discord server.");
        ModuleManager.Result result = setup.build(guild, answers, delete, actor(guild, player));
        if (result.ok()) ctx.game.audit().record(actor, "discord.build", guildId, delete.size() + " to delete");
        return result;
    }

    /** For the game: says what would happen, and builds after "confirm". Never deletes. */
    public ModuleManager.Result buildFromGame(String guildId, boolean confirmed, UUID player, String actor) {
        Guild guild = guild(guildId);
        if (guild == null) return fail("The bot is not connected to that Discord server.");
        try {
            return confirmed ? build(guildId, "", List.of(), player, actor) : new ModuleManager.Result(true, setup.inWords(guild));
        } catch (IllegalArgumentException e) {
            return fail(e.getMessage());
        }
    }

    public ModuleManager.Result post(String guildId, String part, String channelId, UUID player) {
        Guild guild = guild(guildId);
        return guild == null || !channelId.matches("\\d{15,20}") ? fail("The bot is not connected to that Discord server.") : setup.post(guild, part, channelId, actor(guild, player));
    }

    /** The launcher has an address for friends; every Discord server that has no other one shows it. */
    public void address(String address, String bedrock) {
        JDA jda = ctx.connected();
        setup.addressFromLauncher(jda == null ? List.of() : jda.getGuilds(), address, bedrock);
    }

    private static boolean isPlace(GuildOptions.Option o) {
        return switch (o.type()) {
            case CHANNEL, CATEGORY, ROLE, CHANNELS, ROLES -> true;
            default -> false;
        };
    }

    /** A setting of the whole server that is shown with the Discord ones too. */
    private boolean global(String key) {
        return ctx.game.settings().registry().setting(key) != null;
    }

    private void write(Guild guild, GuildOptions.Option o, String value) {
        String key = o.key();
        String g = guild.getId();
        if (key.equals(ChatBridge.SETTING_KEY)) {
            bridge.choose(store, guild, value.isEmpty() ? null : value);
        } else if (key.startsWith(GuildOptions.FEED)) {
            feeds.set(g, FeedKind.valueOf(key.substring(GuildOptions.FEED.length())), value.isEmpty() ? null : value);
        } else if (key.startsWith(GuildModules.KEY_PREFIX)) {
            ctx.modules.setAllowed(g, key.substring(GuildModules.KEY_PREFIX.length()), !value.equals("false"));
            resync.run();
        } else if (key.startsWith(GuildOptions.AUTOMOD)) { // remembers what it read
            if (value.isEmpty()) autoMod.remove(g, key);
            else autoMod.put(g, key, value);
        } else ctx.config.set(g, key, value);
    }

    /** A value in words. */
    public String describe(String guildId, GuildOptions.Option o, String value) {
        if (value.isEmpty()) return "not set";
        return switch (o.type()) {
            case CHANNEL, CATEGORY, ROLE -> name(guildId, value);
            case CHANNELS, ROLES -> String.join(", ", java.util.Arrays.stream(value.split(",")).map(id -> name(guildId, id)).toList());
            default -> value;
        };
    }

    /** Why this channel or role can't be used for that, or null. */
    private static String problem(Guild guild, GuildOptions.Option o, String id) {
        return switch (o.type()) {
            case CHANNEL, CHANNELS -> channelProblem(guild.getTextChannelById(id), o.use());
            case CATEGORY -> guild.getCategoryById(id) == null ? "That category does not exist." : null;
            case ROLE, ROLES -> roleProblem(guild.getRoleById(id), o.use());
            default -> null;
        };
    }

    private static String channelProblem(TextChannel c, GuildOptions.Use use) {
        if (c == null) return "That text channel does not exist.";
        if (use == GuildOptions.Use.ANY) return null;
        if (!c.canTalk() || !c.getGuild().getSelfMember().hasPermission(c, Permission.MESSAGE_EMBED_LINKS)) return "The bot can't write in #" + c.getName() + ".";
        return use == GuildOptions.Use.STAFF && c.getGuild().getPublicRole().hasPermission(c, Permission.VIEW_CHANNEL) ? "Everyone can read #" + c.getName() + ", and this is for staff only." : null;
    }

    private static String roleProblem(Role r, GuildOptions.Use use) {
        if (r == null) return "That role does not exist.";
        if (use == GuildOptions.Use.GIVE) return RoleSafety.problem(r);
        return r.isPublicRole() || r.isManaged() ? "That role can't be chosen." : null;
    }

    private Guild guild(String id) {
        JDA jda = ctx.connected();
        return jda == null || !id.matches("\\d{15,20}") ? null : jda.getGuildById(id);
    }

    private static ModuleManager.Result fail(String text) {
        return new ModuleManager.Result(false, text);
    }

    // ---- for the launcher; docs/SETTINGS.md describes it

    public DataObject json() {
        List<Server> all = servers();
        DataArray servers = DataArray.empty();
        if (all != null) for (Server s : all) servers.add(DataObject.empty().put("id", s.id()).put("name", s.name()));
        return DataObject.empty().put("version", 1).put("connected", all != null).put("servers", servers);
    }

    /** Null when the bot is not in that Discord server. Channels and roles are listed once, with what each can be used for. */
    public DataObject json(String guildId) {
        Map<String, String> values = values(guildId);
        Guild guild = guild(guildId);
        if (values == null || guild == null) return null;
        DataArray channels = DataArray.empty();
        for (TextChannel c : guild.getTextChannels()) channels.add(named(c.getId(), "#" + c.getName()).put("post", channelProblem(c, GuildOptions.Use.POST) == null).put("staff", channelProblem(c, GuildOptions.Use.STAFF) == null));
        DataArray categories = DataArray.empty();
        guild.getCategories().forEach(c -> categories.add(named(c.getId(), c.getName())));
        DataArray roles = DataArray.empty();
        for (Role r : guild.getRoles()) if (roleProblem(r, GuildOptions.Use.ANY) == null) roles.add(named(r.getId(), r.getName()).put("give", roleProblem(r, GuildOptions.Use.GIVE) == null));
        DataArray groups = DataArray.empty();
        for (GuildOptions.Group g : groups()) {
            DataArray options = DataArray.empty();
            for (GuildOptions.Option o : g.options()) {
                DataObject one = DataObject.empty().put("key", o.key()).put("name", o.name()).put("about", o.about()).put("type", o.type().name().toLowerCase(Locale.ROOT))
                        .put("value", values.get(o.key())).put("fallback", o.fallback());
                switch (o.type()) {
                    case NUMBER -> one.put("min", o.min()).put("max", o.max());
                    case TEXT -> one.put("max", o.max());
                    case CHOICE -> one.put("choices", DataArray.fromCollection(o.choices()));
                    case CHANNEL, CATEGORY, ROLE, CHANNELS, ROLES -> one.put("use", o.use().name().toLowerCase(Locale.ROOT));
                    default -> { }
                }
                options.add(one);
            }
            groups.add(DataObject.empty().put("id", g.id()).put("name", g.name()).put("about", g.about()).put("running", running(g)).put("options", options));
        }
        return DataObject.empty().put("id", guildId).put("channels", channels).put("categories", categories).put("roles", roles).put("groups", groups);
    }

    private static DataObject named(String id, String name) {
        return DataObject.empty().put("id", id).put("name", name);
    }
}
