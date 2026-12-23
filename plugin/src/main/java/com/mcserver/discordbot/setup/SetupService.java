package com.mcserver.discordbot.setup;

import com.mcserver.discordbot.bridge.ChatBridge;
import com.mcserver.discordbot.community.CommunitySettings;
import com.mcserver.discordbot.guild.logs.LogsCommand;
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

    /** The channel that is the Minecraft chat of this server now, or null. */
    public String chatChannel(Guild guild) {
        String id = bridge.getChannelId();
        return id == null || id.isBlank() || guild.getTextChannelById(id) == null ? null : id;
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
     */
    public List<String> configure(Guild guild, SetupPlanner.Plan plan, ServerBuilder.Result result, boolean chatPicked, String welcome) {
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
                    boolean none = bridge.getChannelId() == null || bridge.getChannelId().isBlank();
                    if (none || chatPicked && !target.equals(bridge.getChannelId())) {
                        settings.set(id, ChatBridge.SETTING_KEY, target);
                        settings.removeOthers(ChatBridge.SETTING_KEY, id);
                        bridge.setChannelId(target);
                        lines.add("Minecraft chat and Discord chat meet in <#" + target + ">");
                    }
                }
                case "log-channel" -> fillBlank(id, "log-channel-id", target, "Moderation log: <#" + target + ">", lines);
                case "event-log-channel" -> fillBlank(id, LogsCommand.CHANNEL, target, "Server log: <#" + target + ">", lines);
                case "suggestion-channel" -> fillBlank(id, SupportSettings.SUGGESTION_CHANNEL, target, "Suggestions go to <#" + target + ">", lines);
                case "report-channel" -> fillBlank(id, "report-channel-id", target, "Reports go to <#" + target + ">", lines);
                case "rules-channel" -> fillBlank(id, RULES_CHANNEL_KEY, target, "Rules channel: <#" + target + ">", lines);
                case "ticket-category" -> fillBlank(id, "ticket-category-id", target, "Tickets are created under the category <#" + target + ">", lines);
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
