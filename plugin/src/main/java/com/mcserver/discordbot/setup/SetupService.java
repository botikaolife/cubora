package com.mcserver.discordbot.setup;

import com.mcserver.discordbot.bridge.ChatBridge;
import com.mcserver.discordbot.bridge.ConsoleChannel;
import com.mcserver.discordbot.community.CommunitySettings;
import com.mcserver.discordbot.guild.logs.LogsCommand;
import com.mcserver.discordbot.guild.tickets.TicketDesk;
import com.mcserver.discordbot.support.SupportSettings;
import com.mcserver.discordbot.linking.LinkedRoleService;
import com.mcserver.discordbot.util.SettingsStore;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Role;
import net.dv8tion.jda.api.entities.UserSnowflake;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Wires what the server builder made into Cubora's settings. The rule is "fill blanks only": a channel,
 * role or switch an admin already chose is never overwritten by the wizard.
 */
public class SetupService {

    public static final String THEME_KEY = "setup.theme";
    public static final String DONE_KEY = "setup.completed-at";
    public static final String DM_SENT_KEY = "setup.dm-sent";
    public static final String CHOICES_KEY = "setup.choices";
    public static final String MADE_KEY = "setup.made";
    /** What people type into Minecraft to join; shown in the how-to-join channel. */
    public static final String ADDRESS_KEY = "server.address";
    /** Where phones and consoles join, as {@code host:port}. Only the launcher sets it. */
    public static final String BEDROCK_KEY = "server.bedrock-address";
    /** The address the launcher put in. While it is still the present one, the launcher may change it. */
    static final String ADDRESS_AUTO = "server.address-auto";
    /** The locked voice channel whose name is the address. */
    static final String ADDRESS_CHANNEL = "setup.address-channel-id";
    /** The locked voice channels under it: the version, and how many are playing. */
    static final String VERSION_CHANNEL = "setup.version-channel-id";
    static final String PLAYERS_CHANNEL = "setup.players-channel-id";
    /** The channels the bot renames by itself. */
    public static final List<String> INFO_CHANNEL_KEYS = List.of(ADDRESS_CHANNEL, VERSION_CHANNEL, PLAYERS_CHANNEL);
    /** Whether the bot answers when somebody asks for the address or the version: {@code on} unless switched off. */
    public static final String ANSWERS_KEY = "server.answers";
    static final String TICKET_TOPICS = "Help | Report a player | Something is broken | Idea | Something else";
    public static final String RULES_CHANNEL_KEY = "rules.channel-id";

    private final SettingsStore settings;
    private final CommunitySettings community;
    private final ChatBridge bridge;
    private final Supplier<String> configLinkedRole;

    public SetupService(SettingsStore settings, CommunitySettings community, ChatBridge bridge, Supplier<String> configLinkedRole) {
        this.settings = settings;
        this.community = community;
        this.bridge = bridge;
        this.configLinkedRole = configLinkedRole;
    }

    public boolean isConfigured(String guildId) {
        return settings.get(guildId, THEME_KEY) != null;
    }

    public String themeOf(String guildId) {
        return settings.get(guildId, THEME_KEY);
    }

    /** The answers of the last build on this server, or null when it was never built this way. */
    public SetupChoices choices(String guildId) {
        return SetupChoices.decode(settings.get(guildId, CHOICES_KEY));
    }

    public MadeItems made(String guildId) {
        return MadeItems.decode(settings.get(guildId, MADE_KEY));
    }

    /** The address people join with, or blank. */
    public String address(String guildId) {
        return settings.get(guildId, ADDRESS_KEY, "");
    }

    /** The Bedrock address, or blank. */
    String bedrock(String guildId) {
        return settings.get(guildId, BEDROCK_KEY, "");
    }

    void storeBedrock(String guildId, String address) {
        settings.set(guildId, BEDROCK_KEY, address);
    }

    /** True when nobody chose another address by hand. */
    boolean addressIsOurs(String guildId) {
        String now = address(guildId);
        return now.isBlank() || now.equals(settings.get(guildId, ADDRESS_AUTO, ""));
    }

    void storeAddress(String guildId, String address, boolean auto) {
        settings.set(guildId, ADDRESS_KEY, address);
        if (auto) settings.set(guildId, ADDRESS_AUTO, address);
    }

    boolean answersQuestions(String guildId) {
        return !"false".equalsIgnoreCase(settings.get(guildId, ANSWERS_KEY, "true"));
    }

    /** The stored id of one of the locked channels, or blank. */
    String infoChannel(String guildId, String key) {
        return settings.get(guildId, key, "");
    }

    void storeInfoChannel(String guildId, String key, String channelId) {
        settings.set(guildId, key, channelId);
    }

    /** The locked channels: they are ours, and so never "old". */
    Set<String> infoChannels(String guildId) {
        // The console channel is no part of a build either, and never "old".
        return java.util.stream.Stream.concat(INFO_CHANNEL_KEYS.stream(), java.util.stream.Stream.of(ConsoleChannel.CHANNEL_KEY))
                .map(key -> infoChannel(guildId, key)).filter(id -> !id.isBlank()).collect(java.util.stream.Collectors.toSet());
    }

    /** A stored value of one Discord server, or blank. */
    String setting(String guildId, String key) {
        return settings.get(guildId, key, "");
    }

    void setSetting(String guildId, String key, String value) {
        settings.set(guildId, key, value);
    }

    /** The channel that is the Minecraft chat of this server now, or null. */
    public String chatChannel(Guild guild) {
        return bridge.channelIn(guild);
    }

    /** Remembers the answers and what was made, so the next {@code /setup} starts from here. */
    public void remember(String guildId, SetupChoices choices, ServerBuilder.Result result) {
        settings.set(guildId, CHOICES_KEY, choices.encode());
        settings.set(guildId, MADE_KEY, made(guildId).with(result.made()).encode());
    }

    /**
     * Applies the bindings of the plan. Returns plain-language lines for the completion summary.
     *
     * @param chatPicked true when the admin chose the shared chat channel in the wizard: that choice does replace the old one
     * @param welcome    the theme's welcome text, or blank
     * @param deleted    ids of the channels and roles this run deleted; a setting that names one counts as blank
     */
    public List<String> configure(Guild guild, SetupPlanner.Plan plan, ServerBuilder.Result result, boolean chatPicked, String welcome,
                                  Set<String> deleted) {
        forget(guild.getId(), deleted);
        List<String> lines = new ArrayList<>();
        String id = guild.getId();
        Map<String, String> ids = result.ids();

        for (Map.Entry<String, String> binding : plan.bindings().entrySet()) {
            String target = ids.get(binding.getValue());
            if (target == null) continue; // that item failed to build
            switch (binding.getKey()) {
                case "welcome-channel" -> {
                    if (community.message(id, CommunitySettings.WELCOME).channelId().isBlank()) {
                        community.setChannel(id, CommunitySettings.WELCOME, target);
                        community.setEnabled(id, CommunitySettings.WELCOME, true);
                        if (!welcome.isBlank() && community.message(id, CommunitySettings.WELCOME).template().equals(CommunitySettings.DEFAULT_WELCOME)) {
                            community.setTemplate(id, CommunitySettings.WELCOME, welcome);
                            community.setEmbed(id, CommunitySettings.WELCOME, true);
                        }
                        lines.add("Welcome messages: on, in <#" + target + ">");
                    }
                }
                case "goodbye-channel" -> {
                    if (community.message(id, CommunitySettings.GOODBYE).channelId().isBlank()) {
                        community.setChannel(id, CommunitySettings.GOODBYE, target);
                        lines.add("Goodbye channel: <#" + target + "> (still off: `/goodbye on`)");
                    }
                }
                case "bridge-channel" -> {
                    String now = bridge.channelIn(guild);
                    if (now == null || deleted.contains(now) || chatPicked && !target.equals(now)) {
                        bridge.choose(settings, guild, target);
                        lines.add("Minecraft chat and Discord chat meet in <#" + target + ">");
                    }
                }
                case "log-channel" -> fillBlank(id, "log-channel-id", target, "Moderation log: <#" + target + ">", lines);
                case "event-log-channel" -> fillBlank(id, LogsCommand.CHANNEL, target, "Server log: <#" + target + ">", lines);
                case "suggestion-channel" -> fillBlank(id, SupportSettings.SUGGESTION_CHANNEL, target, "Suggestions go to <#" + target + ">", lines);
                case "report-channel" -> fillBlank(id, "report-channel-id", target, "Reports go to <#" + target + ">", lines);
                case "rules-channel" -> fillBlank(id, RULES_CHANNEL_KEY, target, "Rules channel: <#" + target + ">", lines);
                case "ticket-category" -> {
                    fillBlank(id, "ticket-category-id", target, "Tickets are created under the category <#" + target + ">", lines);
                    if (settings.get(id, TicketDesk.TOPICS, "").isBlank()) settings.set(id, TicketDesk.TOPICS, TICKET_TOPICS);
                }
                case "ticket-staff-role" -> fillBlank(id, "ticket-staff-role-id", target, "Ticket staff role: <@&" + target + ">", lines);
                case "member-role" -> {
                    if (community.autoRole(id).memberRoleId().isBlank() && canHandOut(guild, target)) {
                        community.setMemberRole(id, target);
                        community.setAutoRoleEnabled(id, true);
                        lines.add("Autorole: new members get <@&" + target + ">");
                    }
                }
                case "bot-role" -> {
                    if (community.autoRole(id).botRoleId().isBlank() && canHandOut(guild, target)) {
                        community.setBotRole(id, target);
                        lines.add("Bots get <@&" + target + ">");
                    }
                }
                case "linked-role" -> {
                    String configured = configLinkedRole.get();
                    String stored = settings.get(id, "linked.role-id", "");
                    if (stored.isBlank() && (configured == null || configured.isBlank()) && canHandOut(guild, target)) {
                        settings.set(id, "linked.role-id", target);
                        lines.add("Linked role: <@&" + target + "> (given when someone links)");
                    }
                }
                default -> { }
            }
        }
        // Only an Owner role made just now: an older one was handed out by somebody already.
        MadeItems.Made owner = result.fresh().contains("owner") ? result.made().get("owner") : null;
        if (owner != null && canHandOut(guild, owner.id())) {
            guild.addRoleToMember(UserSnowflake.fromId(guild.getOwnerId()), guild.getRoleById(owner.id())).queue(ok -> { }, err -> { });
        }
        settings.set(id, THEME_KEY, plan.theme().id());
        settings.set(id, DONE_KEY, String.valueOf(Instant.now().getEpochSecond()));
        return lines;
    }

    /** Settings that point at something this run deleted go back to blank, so that the new channel or role takes their place. */
    private void forget(String guildId, Set<String> deleted) {
        if (deleted.isEmpty()) return;
        for (String key : List.of("welcome.channel-id", "goodbye.channel-id", "log-channel-id", LogsCommand.CHANNEL, SupportSettings.SUGGESTION_CHANNEL,
                "report-channel-id", RULES_CHANNEL_KEY, "ticket-category-id", "ticket-staff-role-id", CommunitySettings.AUTOROLE_MEMBER_ROLE,
                CommunitySettings.AUTOROLE_BOT_ROLE, "linked.role-id")) {
            if (deleted.contains(settings.get(guildId, key, ""))) settings.remove(guildId, key);
        }
    }

    private void fillBlank(String guildId, String key, String value, String line, List<String> lines) {
        if (settings.get(guildId, key, "").isBlank()) {
            settings.set(guildId, key, value);
            lines.add(line);
        }
    }

    private static boolean canHandOut(Guild guild, String roleId) {
        Role role = guild.getRoleById(roleId);
        return role != null && LinkedRoleService.problem(guild, role) == null;
    }
}
