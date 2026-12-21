package com.mcserver.discordbot.modcmd;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * The Discord-bound moderation commands cannot run without JDA, so this reads their source and ties each
 * fix of 11B3 to the code that has to keep it.
 */
class ModerationWiringSourceTest {

    private static Path root() {
        for (String c : new String[] {"src/main/java", "plugin/src/main/java"}) {
            Path p = Path.of(c);
            if (Files.isDirectory(p)) return p.resolve("com/mcserver/discordbot");
        }
        throw new IllegalStateException("source root not found");
    }

    private static String src(String rel) {
        try { return Files.readString(root().resolve(rel)); } catch (IOException e) { throw new IllegalStateException(e); }
    }

    private static List<Path> commands() throws IOException {
        try (Stream<Path> s = Files.list(root().resolve("commands/moderation"))) {
            return s.filter(p -> p.toString().endsWith(".java")).sorted().toList();
        }
    }

    /** Code without comments, so a sentence in a comment never satisfies or breaks a rule. */
    static String code(String s) {
        return s.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("(?m)//.*$", "");
    }

    @Test void everyCommandIsCovered() throws IOException {
        assertEquals(21, commands().size(), "a new moderation command needs a decision here");
    }

    @Test void banAndMassbanResolveAnIdLikeAMemberAndDoNotReadMentionsAnywhere() {
        for (String f : new String[] {"BanCommand", "MassbanCommand"}) {
            String c = code(src("commands/moderation/" + f + ".java"));
            assertTrue(c.contains("ModerationUtil.resolveMember("), f + " must look an id up as a member");
            assertFalse(c.contains("getMentionedMembers"), f + " must not take a mention from anywhere in the line");
        }
        assertTrue(code(src("commands/moderation/BanCommand.java")).contains("ModTarget.first(args)"));
        assertTrue(code(src("commands/moderation/MassbanCommand.java")).contains("ModTarget.ids(args)"));
        assertTrue(code(src("commands/moderation/MassbanCommand.java")).contains("ModerationUtil.denial("));
    }

    @Test void aMemberThatIsNotCachedIsFetchedNotTreatedAsAbsent() {
        String c = code(src("util/ModerationUtil.java"));
        assertTrue(c.contains("retrieveMemberById"));
        assertTrue(c.contains("UNKNOWN_MEMBER"));
    }

    @Test void reasonsGoThroughTheLimitAndNeverThroughARawJoin() throws IOException {
        List<String> offenders = new ArrayList<>();
        for (Path p : commands()) {
            // Announce joins a message and Nick a nickname: not reasons.
            if (p.getFileName().toString().matches("AnnounceCommand.java|NickCommand.java")) continue;
            String c = code(Files.readString(p));
            if (c.contains("ArgsUtil.joinFrom")) offenders.add(p.getFileName() + " joins a reason by hand");
        }
        assertTrue(offenders.isEmpty(), offenders.toString());
        for (String f : new String[] {"Ban", "Kick", "Mute", "Softban", "Unban", "Massban"}) {
            assertTrue(code(src("commands/moderation/" + f + "Command.java")).contains("ModReason.AUDIT_MAX"), f);
        }
        assertTrue(code(src("commands/moderation/WarnCommand.java")).contains("ModReason.WARN_MAX"));
        assertFalse(code(src("commands/moderation/WarnCommand.java")).contains("truncate("), "a warn reason is refused, not cut");
    }

    @Test void noCommandShowsARawDiscordErrorMessage() throws IOException {
        List<String> offenders = new ArrayList<>();
        for (Path p : commands()) {
            if (code(Files.readString(p)).contains("error.getMessage()")) offenders.add(p.getFileName().toString());
        }
        // SoftbanCommand passes it to ModFailure.describe, which is allowed.
        offenders.remove("SoftbanCommand.java");
        assertTrue(offenders.isEmpty(), "use ModerationUtil.reportFailure: " + offenders);
        assertTrue(code(src("commands/moderation/SoftbanCommand.java")).contains("ModFailure.describe("));
    }

    @Test void refusalsFromTheSharedCheckAreAnsweredPrivately() {
        String c = code(src("util/ModerationUtil.java"));
        assertFalse(c.contains("getChannel().sendMessage("), "canModerate and reportFailure must use replyPrivate");
        assertTrue(c.contains("event.replyPrivate(denial.message())"));
        assertTrue(c.contains("event.replyPrivate(ModFailure.describe("));
    }

    @Test void actionsOnAnotherMemberUseTheSameHierarchyCheck() {
        for (String f : new String[] {"Kick", "Softban", "Mute", "Unmute", "Warn", "ClearWarns", "Role", "Nick", "Ban"}) {
            assertTrue(code(src("commands/moderation/" + f + "Command.java")).contains("ModerationUtil.canModerate("), f);
        }
    }

    @Test void unlockingOnlyOpensWhatThisBotLocked() {
        for (String f : new String[] {"Unlock", "Unlockdown"}) {
            String c = code(src("commands/moderation/" + f + "Command.java"));
            assertTrue(c.contains("LockState.unlock("), f + " must ask the lock rule first");
            assertTrue(c.contains("LockRegistry"), f);
        }
        for (String f : new String[] {"Lock", "Lockdown"}) {
            String c = code(src("commands/moderation/" + f + "Command.java"));
            assertTrue(c.contains("LockState.lock("), f);
            assertTrue(c.contains("locks.track("), f + " must remember what it locked");
        }
    }

    @Test void theLockCommandsGetTheRegistryFromThePlugin() {
        String c = code(src("DiscordBotPlugin.java"));
        for (String f : new String[] {"LockCommand", "UnlockCommand", "LockdownCommand", "UnlockdownCommand"}) {
            assertTrue(c.contains("new " + f + "(lockRegistry)"), f);
        }
    }

    @Test void historyViewsUseTheBoundedText() {
        for (String f : new String[] {"WarningsCommand", "ModLogsCommand"}) {
            String c = code(src("commands/moderation/" + f + ".java"));
            assertTrue(c.contains("ModHistoryView.lines("), f);
            assertFalse(c.contains("StringBuilder"), f + " must not build its own unbounded text");
        }
    }

    @Test void bulkDeleteReportsTheRealOutcome() {
        for (String f : new String[] {"ClearCommand", "PurgeCommand"}) {
            String c = code(src("commands/moderation/" + f + ".java"));
            assertTrue(c.contains("CompletableFuture.allOf("), f);
            assertTrue(c.contains("MESSAGE_HISTORY"), f + " must check its own permission first");
            assertTrue(c.contains(".exceptionally("), f + " must not drop a failed history read");
        }
    }

    @Test void clearingWarningsLeavesAnAuditEntry() {
        assertTrue(code(src("commands/moderation/ClearWarnsCommand.java")).contains("\"CLEARWARNS\""));
    }

    @Test void theCommentStripperWorks() {
        assertEquals("a \n\n", code("a /* x */\n// y\n"));
        assertFalse(code("x(); // error.getMessage()").contains("error.getMessage()"));
        assertFalse(code("/* ArgsUtil.joinFrom */ y();").contains("ArgsUtil.joinFrom"));
    }
}
