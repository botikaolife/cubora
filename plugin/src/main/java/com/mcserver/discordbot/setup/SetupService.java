package com.mcserver.discordbot.setup;

import com.mcserver.discordbot.bridge.ChatBridge;
import com.mcserver.discordbot.community.CommunitySettings;
import com.mcserver.discordbot.linking.LinkedRoleService;
import com.mcserver.discordbot.util.SettingsStore;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Role;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Wires what the server builder made into Minecord's settings. The rule is "fill blanks only": a channel,
 * role or switch an admin already chose is never overwritten by the wizard.
 */
public class SetupService {

    public static final String THEME_KEY = "setup.theme";
    public static final String DONE_KEY = "setup.completed-at";
    public static final String DM_SENT_KEY = "setup.dm-sent";
    public static final String RULES_CHANNEL_KEY = "rules.channel-id";

    private final SettingsStore settings;
    private final CommunitySettings community;
    private final ChatBridge bridge;
    private final Supplier<String> configLinkedRole;
    private final CustomThemeStore customThemes;

    public SetupService(SettingsStore settings, CommunitySettings community, ChatBridge bridge, Supplier<String> configLinkedRole) {
        this.settings = settings;
        this.customThemes = new CustomThemeStore(settings);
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

    public CustomThemeStore customThemes() {
        return customThemes;
    }

    /** The theme to build for this server: a shipped theme, or id {@code custom} from its saved layout. */
    public ThemeResolver resolveTheme(String guildId, String themeId, List<Theme> shipped) {
        return ThemeResolver.resolve(themeId, shipped, customThemes.raw(guildId));
    }

    /** Applies the bindings of the plan. Returns plain-language lines for the completion summary. */
    public List<String> configure(Guild guild, SetupPlanner.Plan plan, ServerBuilder.Result result) {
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
                    if (bridge.getChannelId() == null || bridge.getChannelId().isBlank()) {
                        settings.set(id, ChatBridge.SETTING_KEY, target);
                        settings.removeOthers(ChatBridge.SETTING_KEY, id);
                        bridge.setChannelId(target);
                        lines.add("Minecraft chat bridge: <#" + target + ">");
                    }
                }
                case "log-channel" -> fillBlank(id, "log-channel-id", target, "Log channel: <#" + target + ">", lines);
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
