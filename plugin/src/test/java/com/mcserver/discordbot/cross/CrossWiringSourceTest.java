package com.mcserver.discordbot.cross;

import com.mcserver.discordbot.commands.SlashText;
import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.guild.CommunityModules;
import com.mcserver.discordbot.settings.ModuleCatalog;
import com.mcserver.discordbot.settings.ModuleRegistry;
import com.mcserver.discordbot.settings.ModuleSide;
import net.dv8tion.jda.api.Permission;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/** Reads the sources: rules every cross-platform module has to follow. */
class CrossWiringSourceTest {

    private static final Path ROOT = Files.isDirectory(Path.of("src/main/java")) ? Path.of("src/main/java/com/mcserver/discordbot")
            : Path.of("plugin/src/main/java/com/mcserver/discordbot");

    private static String source(String file) throws IOException {
        return Files.readString(ROOT.resolve(file));
    }

    private static List<Path> sources() throws IOException {
        try (Stream<Path> s = Files.list(ROOT.resolve("cross"))) {
            return s.sorted().toList();
        }
    }

    @Test
    void everyModuleIsRegisteredSwitchableAndNative() {
        ModuleRegistry r = ModuleCatalog.defaults();
        for (CommunityModules.Def d : CrossModules.ALL) {
            assertEquals(ModuleSide.DISCORD, r.module(d.id()).side());
            for (String c : d.commands()) assertTrue(SlashText.NATIVE_COMMANDS.contains(c), c);
            assertFalse(d.botPermissions().contains(Permission.ADMINISTRATOR), d.id());
        }
        for (String off : List.of("discordmoney.pay", "discordmoney.staff", "discordmoney.pay-offline", "notifications.default-on")) {
            assertEquals("false", r.setting(off).defaultValue(), off + " ships off");
        }
    }

    @Test
    void everyCommandAsksWhetherItsModuleIsOn() throws IOException {
        int commands = 0;
        for (Path file : sources()) {
            String s = Files.readString(file);
            // The accounts module's command is the core /link; here it only has the view behind it.
            if (!s.contains("public void executeSlash(") && !s.contains("implements LinkCommand.Account")) continue;
            commands++;
            assertTrue(s.contains("ctx.guildOf(event, CrossModules."), file.getFileName().toString());
        }
        assertEquals(CrossModules.ALL.size(), commands);
    }

    @Test
    void staffCommandsCheckTheTierAndAuditAndButtonsCheckAgain() throws IOException {
        for (String f : List.of("PlayerCommand", "RankSyncCommand", "ModSyncCommand", "McAppealCommand", "MoneyCommand", "RemoteCommand", "FeedsCommand", "ClanCommand", "GameEventCommand", "AutomationOnDiscord", "OpsCommand", "SettingsOnDiscord", "SettingVoteCommand")) {
            String s = source("cross/" + f + ".java");
            assertTrue(s.contains(".atLeast("), f + " checks the staff tier");
            assertTrue(s.contains("ctx.audit("), f + " audits");
        }
        String remote = source("cross/RemoteCommand.java");
        assertTrue(remote.indexOf("denied(member", remote.indexOf("private String switchMaintenance(")) > 0);
        assertTrue(remote.indexOf("denied(member", remote.indexOf("private String decideWhitelist(")) > 0);
        String money = source("cross/MoneyCommand.java");
        int execute = money.indexOf("private String execute(");
        assertTrue(money.indexOf("problem(o, member, user)", execute) < money.indexOf("payNow(", execute), "every rule is checked again before paying");
        assertTrue(money.indexOf("overLimit(o)", execute) < money.indexOf("payNow(", execute));
    }

    @Test
    void syncsCheckBothSidesAndNeverPingAnyone() throws IOException {
        String sync = source("cross/ModSync.java");
        assertTrue(sync.contains("cameFromDiscord(") && sync.contains("getSelfMember().getIdLong()"), "copies are not copied back");
        assertTrue(sync.contains("actorProblem(") && sync.contains("atLeast(Tier.ADMIN)"), "the punisher needs the right on the other side");
        assertTrue(source("cross/RankSync.java").contains("RoleSafety.problem(role)"));
        for (Path file : sources()) {
            String s = Files.readString(file);
            assertFalse(s.contains("MentionType.EVERYONE") || s.contains("setEphemeral(false)"), file.getFileName().toString());
        }
        assertTrue(source("cross/FeedsCommand.java").contains("setAllowedMentions(List.<Message.MentionType>of())"));
    }

    /** Compiles every fixed statement of the package against the real schema, so a wrong column fails here and not live. */
    @Test
    void everySqlStatementFitsTheSchema() throws IOException {
        Pattern statement = Pattern.compile("\"((?:SELECT|INSERT|UPDATE|DELETE) (?:[^\"\\\\]|\\\\.)*)\"((?:\\s*\\+\\s*\"(?:[^\"\\\\]|\\\\.)*\")*)(\\s*\\+)?");
        int checked = 0;
        try (Database db = Database.openInMemory()) {
            for (Path file : sources()) {
                Matcher m = statement.matcher(Files.readString(file));
                while (m.find()) {
                    if (m.group(3) != null) continue; // completed with a table name at run time
                    String sql = m.group(1) + m.group(2).replaceAll("\"\\s*\\+\\s*\"", "").replaceAll("^\\s*\\+\\s*\"|\"$", "");
                    Object[] none = new Object[(int) sql.chars().filter(c -> c == '?').count()];
                    try {
                        db.query("EXPLAIN " + sql, r -> 1, none);
                    } catch (RuntimeException e) {
                        fail(file.getFileName() + ": " + sql + " -> " + e);
                    }
                    checked++;
                }
            }
        }
        assertTrue(checked >= 40, "only " + checked + " statements were found");
    }

    @Test
    void thePluginStartsAndStopsTheModules() throws IOException {
        String s = source("DiscordBotPlugin.java");
        assertTrue(s.contains("crossWiring.start(") && s.contains("crossWiring.listeners()") && s.contains("crossWiring.shutdown()"));
        String wiring = source("cross/CrossWiring.java");
        for (String module : List.of("ACCOUNTS", "CARDS", "RANKSYNC", "MODSYNC", "APPEALS", "EVENTSYNC", "NOTIFY", "FEEDS", "MONEY", "REMOTE", "CLANSYNC", "EVENTCAST", "AUTOCAST", "OPSCAST", "MYDATA")) {
            assertTrue(wiring.contains("bind(CrossModules." + module), module);
        }
    }
}
