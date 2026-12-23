package com.mcserver.discordbot.setup;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/** Reads {@code SetupCommand.java} (no JDA needed): the live-safety model of 10B1 is used where the wizard builds. */
class SetupBuildWiringSourceTest {

    private static String source() throws IOException {
        for (String root : new String[] {"src/main/java", "plugin/src/main/java"}) {
            Path p = Path.of(root, "com/mcserver/discordbot/setup/SetupCommand.java");
            if (Files.exists(p)) return Files.readString(p);
        }
        throw new IOException("SetupCommand.java not found");
    }

    private static int count(String text, String part) {
        int n = 0;
        for (int i = text.indexOf(part); i >= 0; i = text.indexOf(part, i + part.length())) n++;
        return n;
    }

    @Test
    void previewAndBuildBothRunThePreflightAndBuildIsOffOnABlocker() throws IOException {
        String src = source();
        assertEquals(2, count(src, "SetupPreflight.check("), "once for the preview, once when Build is pressed");
        assertTrue(src.contains("withDisabled(!missing.isEmpty() || !check.ok())"));
        assertTrue(src.contains("if (!check.ok())"), "the button handler refuses a blocker too");
        assertTrue(src.contains("check.blockers()") && src.contains("check.warnings()"), "both lists are shown");
    }

    @Test
    void factsComeFromTheGuild() throws IOException {
        String src = source();
        assertTrue(src.contains("guild.getRoles().size()"));
        assertTrue(src.contains("guild.getChannels().size()"));
        assertTrue(src.contains("c.getChannels().size()"));
        assertTrue(src.contains("guild.getSelfMember().getPermissions()"));
    }

    @Test
    void oneBuildPerServerAndTheGuardIsAlwaysReleased() throws IOException {
        String src = source();
        assertEquals(1, count(src, "guard.tryStart("));
        assertEquals(2, count(src, "guard.finish("), "in the worker's finally and when the worker refuses the job");
        int tryStart = src.indexOf("guard.tryStart(");
        int sessionRemove = src.indexOf("sessions.remove(key(guild, member));", tryStart);
        assertTrue(sessionRemove > tryStart, "a refused press keeps the session");
        int finallyAt = src.indexOf("} finally {\n                    guard.finish(guildId);");
        assertTrue(finallyAt > tryStart, "released in a finally");
        assertTrue(src.indexOf("summary = summary(theme, result, configured)") < finallyAt);
    }

    @Test
    void theBuildGetsTheStandardControlAndShowsProgress() throws IOException {
        String src = source();
        assertEquals(1, count(src, "ServerBuilder.build("));
        assertTrue(src.contains("ServerBuilder.build(guild, plan, BuildControl.standard(), report ->"));
        assertTrue(src.contains("BuildControl.progressLine(report.handled(), total)"));
        assertTrue(src.contains("total = plan.items().size()"));
    }
}
