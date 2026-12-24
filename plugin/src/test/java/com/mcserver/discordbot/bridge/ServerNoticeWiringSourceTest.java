package com.mcserver.discordbot.bridge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/**
 * Reads the shipped sources (no JDA or Paper needed) to check the wiring of the start and stop notices, which
 * cannot be run here. A harmless rename of one of these lines fails a test: update the test with the code.
 */
class ServerNoticeWiringSourceTest {

    private static Path root() {
        for (String candidate : new String[] {"src/main", "plugin/src/main"}) {
            Path p = Path.of(candidate);
            if (Files.isDirectory(p)) return p;
        }
        throw new IllegalStateException("plugin sources not found from " + Path.of("").toAbsolutePath());
    }

    private static String read(String relative) throws IOException {
        return Files.readString(root().resolve(relative));
    }

    private static final String PKG = "java/com/mcserver/discordbot/";

    @Test
    void stopNoticeIsPostedBeforeTheModulesStop() throws IOException {
        String s = read(PKG + "DiscordBotPlugin.java");
        int disable = s.indexOf("public void onDisable()");
        int notice = s.indexOf("postStopNotice();", disable);
        int modules = s.indexOf("moduleManager.shutdown();", disable);
        int jda = s.indexOf("jda.shutdownNow();", disable);
        assertTrue(disable > 0 && notice > disable, "onDisable must call postStopNotice");
        assertTrue(notice < modules, "the notice must come before the module stop (which switches the bridge off)");
        assertTrue(notice < jda, "the notice must come before the gateway is shut down");
    }

    @Test
    void stopNoticeChecksTheSwitchAndWaitsOnlyBriefly() throws IOException {
        String s = read(PKG + "DiscordBotPlugin.java");
        int at = s.indexOf("private void postStopNotice()");
        assertTrue(at > 0);
        String body = s.substring(at, s.indexOf("\n    }\n", at));
        assertTrue(body.contains("relays(BridgeEvent.SERVER)"));
        assertTrue(body.contains("sendNoticeAndWait("));
        assertTrue(body.contains(", 3000)"), "the wait must be exactly 3 seconds");
        assertFalse(body.contains(".complete()"), "a blocking call with no bound could hang the shutdown");
    }

    @Test
    void theWaitIsBoundedAndNeverThrows() throws IOException {
        String s = read(PKG + "bridge/ChatBridge.java");
        int at = s.indexOf("public boolean sendNoticeAndWait(");
        String body = s.substring(at, s.indexOf("\n    }\n", at));
        assertTrue(body.contains(".get(timeoutMillis, TimeUnit.MILLISECONDS)"));
        assertTrue(body.contains("catch (Exception e)"));
        assertTrue(body.contains("Thread.currentThread().interrupt()"));
        assertFalse(body.contains(".complete()"));
    }

    @Test
    void startNoticeIsBuiltOnTheMainThreadAndSentOnceOnReady() throws IOException {
        String plugin = read(PKG + "DiscordBotPlugin.java");
        assertTrue(plugin.contains("new ServerNoticeListener(chatBridge, ServerNotice.started("));
        assertTrue(plugin.contains("Bukkit.getMaxPlayers()"));
        String l = read(PKG + "bridge/ServerNoticeListener.java");
        assertTrue(l.contains("sent.compareAndSet(false, true)"));
        assertTrue(l.contains("bridge.relays(BridgeEvent.SERVER)"));
        assertFalse(l.contains("org.bukkit") || l.contains("Bukkit."), "the gateway thread must not call Bukkit");
    }

    @Test
    void noticesNeverPingAndGoThroughTheChannelLookup() throws IOException {
        String s = read(PKG + "bridge/ChatBridge.java");
        int at = s.indexOf("public void sendNotice(");
        String body = s.substring(at, s.indexOf("\n    }\n", at));
        assertTrue(body.contains("channels()"));
        assertTrue(body.contains("sendMessageEmbeds("));
        // An embed description does not ping; the text is also escaped by ServerNotice.
        assertFalse(body.contains(".complete()"));
    }

    @Test
    void theSwitchIsOfferedEverywhereTheOthersAre() throws IOException {
        assertTrue(read(PKG + "commands/SlashSpecs.java").contains("\"advancements\", \"server\", \"discord\""));
        assertTrue(read(PKG + "commands/utility/BridgeCommand.java").contains("advancements|server|discord"));
        String yml = read("resources/config.yml");
        int at = yml.indexOf("minecraft-to-discord:");
        assertTrue(yml.substring(at, yml.indexOf("\nlinking:", at)).contains("    server: true"));
    }

    @Test
    void everyBridgeEventHasAConfigPathInTheShippedFile() throws IOException {
        String yml = read("resources/config.yml");
        for (BridgeEvent e : BridgeEvent.values()) {
            String leaf = e.legacyPath().substring(e.legacyPath().lastIndexOf('.') + 1);
            assertTrue(yml.contains("  " + leaf + ":") || yml.contains("    " + leaf + ":"), "config.yml misses " + e.legacyPath());
        }
        assertEquals(6, BridgeEvent.values().length);
    }
}
