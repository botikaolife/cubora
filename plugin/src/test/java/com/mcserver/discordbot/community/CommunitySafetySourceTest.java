package com.mcserver.discordbot.community;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** Reads the JDA-bound sources, which cannot be driven without a Discord connection. */
class CommunitySafetySourceTest {

    private static String source(String file) throws IOException {
        return Files.readString(Path.of("src/main/java/com/mcserver/discordbot", file));
    }

    @Test
    void theInvokerIsCheckedBeforeARoleIsStored() throws IOException {
        String auto = source("community/AutoRoleCommand.java");
        int check = auto.indexOf("CommunityRules.assignProblem(");
        assertTrue(check > 0 && check < auto.indexOf("settings.setMemberRole("));
        assertTrue(check < auto.indexOf("settings.setBotRole(id, target.getId())"));
        String linked = source("community/LinkedRoleCommand.java");
        check = linked.indexOf("CommunityRules.assignProblem(");
        assertTrue(check > 0 && check < linked.indexOf("settings.set(guild.getId(), SETTING_KEY, role.getId())"));
    }

    @Test
    void prefixRepliesPingNobody() throws IOException {
        assertTrue(source("commands/MessageContext.java")
                .contains("setAllowedMentions(EnumSet.noneOf(Message.MentionType.class))"));
    }
}
