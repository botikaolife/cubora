package com.mcserver.discordbot.setup;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Reads {@code ServerBuilder.java} and {@code SetupCommand.java} (no JDA needed): the live-safety wiring is where it must be. */
class BuilderWiringSourceTest {

    private static String read(String file) throws IOException {
        for (String root : new String[] {"src/main/java", "plugin/src/main/java"}) {
            Path p = Path.of(root, "com/mcserver/discordbot/setup/" + file);
            if (Files.exists(p)) return Files.readString(p);
        }
        throw new IOException(file + " not found");
    }

    private static List<Integer> indexes(String text, String part) {
        List<Integer> out = new ArrayList<>();
        for (int i = text.indexOf(part); i >= 0; i = text.indexOf(part, i + part.length())) out.add(i);
        return out;
    }

    /** True if {@code at} lies inside the parentheses of the nearest earlier {@code run.attempt(} or {@code run.call(}. */
    static boolean insideRun(String src, int at) {
        int start = Math.max(src.lastIndexOf("run.attempt(", at), src.lastIndexOf("run.call(", at));
        if (start < 0) return false;
        int open = src.indexOf('(', start);
        int depth = 0;
        for (int i = open; i < at; i++) {
            char c = src.charAt(i);
            if (c == '(') depth++;
            else if (c == ')') depth--;
        }
        return depth > 0;
    }

    @Test
    void everyBlockingDiscordCallInTheBuilderRunsUnderTheBuildControl() throws IOException {
        String src = read("ServerBuilder.java");
        List<Integer> calls = indexes(src, ".complete()");
        assertTrue(calls.size() >= 4, "roles twice, categories, voice and text channels: " + calls.size());
        for (int at : calls) {
            int line = (int) src.substring(0, at).chars().filter(c -> c == '\n').count() + 1;
            assertTrue(insideRun(src, at), "complete() on line " + line + " is outside BuildRun");
        }
    }

    @Test
    void theBuilderMakesNothingWithQueueOrSubmit() throws IOException {
        String src = read("ServerBuilder.java");
        assertFalse(src.contains(".queue("), "an unawaited call would skip the control and the report");
        assertFalse(src.contains(".submit("));
    }

    @Test
    void theInsideRunCheckItselfCatchesACallOutsideTheRun() {
        String ok = "x = run.attempt(T, l, () -> { return action.complete(); });";
        String bad = "x = run.attempt(T, l, () -> { return 1; });\ny = action.complete();";
        assertTrue(insideRun(ok, ok.indexOf(".complete()")));
        assertFalse(insideRun(bad, bad.indexOf(".complete()")));
        assertFalse(insideRun("action.complete();", 6));
    }

    @Test
    void theBuilderTakesTheControlAndProgressAndReportsSkipped() throws IOException {
        String src = read("ServerBuilder.java");
        assertTrue(src.contains("new BuildRun(control, report, ServerBuilder::errorCode, progress)"));
        assertTrue(src.contains("skipped"));
    }

    @Test
    void theFinalSummaryGoesThroughTheBoundedViewAndTheFallbackChain() throws IOException {
        String src = read("SetupCommand.java");
        assertTrue(src.contains("SummaryView.fields("), "summary fields are cut by SummaryView");
        assertTrue(src.contains("SummaryView.title("));
        assertTrue(src.contains("SummaryView.stopped(e.getMessage())"), "a failure message is cut too");
        assertFalse(src.contains("addField(\"Created"), "no field built outside SummaryView");
        assertFalse(src.contains("private static String lines("), "the unbounded helper is gone");
        assertEquals(1, indexes(src, "deliver(event, summary, mention, built)").size());
        assertFalse(src.contains("editOriginalEmbeds(summary).setComponents(List.of()).queue(ok -> { }, err -> { })"),
                "the summary edit no longer swallows its failure");
    }

    @Test
    void deliveryTriesEditThenPrivateFollowUpThenDmThenAChannelNotice() throws IOException {
        String src = read("SetupCommand.java");
        int edit = src.indexOf("event.getHook().editOriginalEmbeds(summary)");
        int followUp = src.indexOf("event.getHook().sendMessageEmbeds(summary).setEphemeral(ReplyPolicy.isPrivate(ReplyPolicy.Surface.SETUP_WIZARD))");
        int dm = src.indexOf("event.getUser().openPrivateChannel()");
        int channel = src.indexOf("event.getChannel().sendMessage(SummaryView.fallbackNotice(");
        assertTrue(edit > 0 && edit < followUp && followUp < dm && dm < channel, "order of the fallbacks");
        assertEquals(2, indexes(src, "notifyChannel(event, mention, result)").size(), "both a failed DM and a failed open end in the notice");
        assertFalse(src.contains("sendMessageEmbeds(summary).queue(ok -> { }, dmError -> { })"));
    }

    @Test
    void theChannelNoticeNeverCarriesTheSummaryItself() throws IOException {
        String src = read("SetupCommand.java");
        int at = src.indexOf("private static void notifyChannel");
        assertTrue(at > 0);
        String body = src.substring(at, src.indexOf("\n    }\n", at));
        assertFalse(body.contains("summary"), "a private wizard must not post item names in a public channel");
        for (String list : new String[] {"created", "failed", "skipped", "reused"}) {
            assertEquals(indexes(body, "." + list + "()").size(), indexes(body, "." + list + "().size()").size(),
                    "only the count of " + list + " may reach the channel, never the list");
        }
    }

    @Test
    void theGuardIsReleasedBeforeTheSummaryIsDelivered() throws IOException {
        String src = read("SetupCommand.java");
        int finallyAt = src.indexOf("} finally {\n                    guard.finish(guildId);");
        int deliverAt = src.indexOf("deliver(event, summary, mention, built)");
        assertTrue(finallyAt > 0 && deliverAt > finallyAt, "a slow Discord edit must not hold the server's build slot");
    }
}
