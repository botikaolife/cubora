package com.mcserver.discordbot.cross;

import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.util.Tasks;
import io.papermc.paper.chat.ChatRenderer;
import io.papermc.paper.event.player.AsyncChatEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.GuildVoiceState;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.Role;
import net.dv8tion.jda.api.events.guild.member.GuildMemberRoleAddEvent;
import net.dv8tion.jda.api.events.guild.member.GuildMemberRoleRemoveEvent;
import net.dv8tion.jda.api.events.guild.voice.GuildVoiceUpdateEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

/**
 * Shows a linked player's Discord rank in Minecraft: the name and colour of their highest role that Discord lists
 * separately, in front of the name above the head, in the TAB list and in chat; a note sign in the TAB list while they
 * are in a voice call; and {@code /incall}. Part of the rank sync module, each with its own switch.
 */
public final class NameTags extends ListenerAdapter implements Listener {

    static final String SWITCH_TAGS = "ranksync.name-tags";
    static final String SWITCH_VOICE = "ranksync.voice-status";
    private static final String TEAMS = "cbr";

    /** @param label empty = no rank to show */
    record Tag(String label, int rgb, String team, boolean inCall) { }

    private final CrossContext ctx;
    private final Map<UUID, Tag> shown = new ConcurrentHashMap<>();

    NameTags(CrossContext ctx) {
        this.ctx = ctx;
    }

    // ---- triggers

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        ctx.tasks.later(1, this::tick);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        shown.remove(event.getPlayer().getUniqueId());
        leaveTeam(event.getPlayer().getName());
    }

    @Override
    public void onGuildMemberRoleAdd(GuildMemberRoleAddEvent event) {
        soon();
    }

    @Override
    public void onGuildMemberRoleRemove(GuildMemberRoleRemoveEvent event) {
        soon();
    }

    @Override
    public void onGuildVoiceUpdate(GuildVoiceUpdateEvent event) {
        soon();
    }

    private void soon() {
        if (ctx.running(CrossModules.RANKSYNC)) ctx.tasks.later(1, this::tick);
    }

    // ---- one look

    /** Community timer thread. */
    void tick() {
        JDA jda = ctx.connected();
        if (jda == null || !ctx.running(CrossModules.RANKSYNC)) return;
        boolean tags = ctx.setting(SWITCH_TAGS);
        boolean voice = ctx.setting(SWITCH_VOICE);
        List<UUID> online = ctx.bridge.callSyncBlocking(() -> Bukkit.getOnlinePlayers().stream().map(Player::getUniqueId).toList());
        for (UUID uuid : online) {
            Tag tag = tags || voice ? look(jda, uuid, tags, voice) : null;
            if (tag == null && !shown.containsKey(uuid)) continue;
            Tasks.sync(ctx.plugin, () -> apply(uuid, tag));
        }
    }

    private Tag look(JDA jda, UUID uuid, boolean tags, boolean voice) {
        String discordId = ctx.links.getDiscordId(uuid);
        if (discordId == null) return null;
        Role best = null;
        boolean inCall = false;
        for (Guild guild : jda.getGuilds()) {
            if (!ctx.modules.isOn(guild.getId(), CrossModules.RANKSYNC)) continue;
            Member member = CrossContext.member(guild, discordId).member();
            if (member == null) continue;
            GuildVoiceState state = member.getVoiceState();
            inCall |= voice && state != null && state.getChannel() != null;
            if (!tags || best != null) continue;
            // Highest first. A role counts when Discord shows its members apart and it is not a bot's own.
            for (Role role : member.getRoles()) {
                if (role.isHoisted() && !role.isManaged() && !TagRules.label(role.getName()).isEmpty()) {
                    best = role;
                    break;
                }
            }
        }
        if (best == null) return inCall ? new Tag("", 0, "", true) : null;
        java.awt.Color colour = best.getColors().getPrimary();
        int rgb = colour == null ? 0xFFFFFF : colour.getRGB() & 0xFFFFFF;
        return new Tag(TagRules.label(best.getName()), rgb, TagRules.team(best.getPosition(), best.getId()), inCall);
    }

    /** Main thread. */
    private void apply(UUID uuid, Tag tag) {
        Player player = Bukkit.getPlayer(uuid);
        if (player == null) return;
        if (tag == null) {
            shown.remove(uuid);
            player.playerListName(LegacyComponentSerializer.legacySection().deserialize(player.getDisplayName()));
            leaveTeam(player.getName());
            return;
        }
        shown.put(uuid, tag);
        // The display name, so a /nick stays.
        Component name = LegacyComponentSerializer.legacySection().deserialize(player.getDisplayName());
        if (!tag.label().isEmpty()) name = prefix(tag).append(Component.empty().color(TextColor.color(tag.rgb())).append(name));
        if (tag.inCall()) name = name.append(Component.text(" \u266a", NamedTextColor.GREEN));
        player.playerListName(name);

        Scoreboard board = Bukkit.getScoreboardManager().getMainScoreboard();
        Team current = board.getEntryTeam(player.getName());
        // A team another feature or the owner put them in stays.
        if (current != null && !current.getName().startsWith(TEAMS)) return;
        if (tag.label().isEmpty()) {
            leaveTeam(player.getName());
            return;
        }
        Team team = board.getTeam(tag.team());
        if (team == null) team = board.registerNewTeam(tag.team());
        team.prefix(prefix(tag));
        team.color(NamedTextColor.nearestTo(TextColor.color(tag.rgb())));
        if (current != null && !current.equals(team)) current.removeEntry(player.getName());
        team.addEntry(player.getName());
    }

    private static Component prefix(Tag tag) {
        return Component.text("[" + tag.label() + "] ", TextColor.color(tag.rgb()));
    }

    private static void leaveTeam(String entry) {
        Team team = Bukkit.getScoreboardManager().getMainScoreboard().getEntryTeam(entry);
        if (team != null && team.getName().startsWith(TEAMS)) team.removeEntry(entry);
    }

    /** After whoever else formats chat, the rank goes in front, unless their line already names it. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onChat(AsyncChatEvent event) {
        Tag tag = shown.get(event.getPlayer().getUniqueId());
        if (tag == null || tag.label().isEmpty()) return;
        ChatRenderer before = event.renderer();
        event.renderer((source, displayName, message, viewer) -> {
            Component line = before.render(source, displayName, message, viewer);
            String plain = PlainTextComponentSerializer.plainText().serialize(line).toLowerCase(Locale.ROOT);
            return plain.contains("[" + tag.label().toLowerCase(Locale.ROOT) + "]") ? line : prefix(tag).append(line);
        });
    }

    /** Takes every name, team and mark back. Main thread. */
    void clear() {
        for (UUID uuid : List.copyOf(shown.keySet())) apply(uuid, null);
        Scoreboard board = Bukkit.getScoreboardManager().getMainScoreboard();
        for (Team team : new ArrayList<>(board.getTeams())) if (team.getName().startsWith(TEAMS)) team.unregister();
        shown.clear();
    }

    // ---- /incall

    /** Who is in a Discord voice call right now, with Minecraft names where the accounts are linked. Main thread. */
    void inCall(CommandSender sender) {
        JDA jda = ctx.connected();
        if (jda == null) {
            Msg.err(sender, "The Discord bot is not connected.");
            return;
        }
        if (!ctx.setting(SWITCH_VOICE)) {
            Msg.err(sender, "Seeing Discord calls is switched off on this server.");
            return;
        }
        boolean any = false;
        for (Guild guild : jda.getGuilds()) {
            if (!ctx.modules.isOn(guild.getId(), CrossModules.RANKSYNC)) continue;
            for (var channel : guild.getVoiceChannels()) {
                // A channel not everyone may see stays private in the game as well.
                if (!guild.getPublicRole().hasPermission(channel, net.dv8tion.jda.api.Permission.VIEW_CHANNEL)) continue;
                List<String> names = channel.getMembers().stream().filter(m -> !m.getUser().isBot()).map(m -> {
                    String minecraft = ctx.links.getMinecraftNameByDiscordId(m.getId());
                    return minecraft != null ? minecraft : m.getEffectiveName().replaceAll("[\\p{Cntrl}\u00a7]", "");
                }).toList();
                if (names.isEmpty()) continue;
                any = true;
                Msg.info(sender, "\u266a " + channel.getName().replaceAll("[\\p{Cntrl}\u00a7]", "") + ": " + String.join(", ", names));
            }
        }
        if (!any) Msg.info(sender, "Nobody is in a Discord call right now.");
    }
}
