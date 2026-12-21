package com.mcserver.discordbot.bridge;

import net.dv8tion.jda.api.events.session.ReadyEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Posts the "server started" notice once, when the bot first finishes connecting. The text is built on the
 * main thread in onEnable (it reads Bukkit), so this gateway thread only sends a ready-made string.
 * A later reconnect that fires another ready event does not post it again.
 */
public class ServerNoticeListener extends ListenerAdapter {

    private final ChatBridge bridge;
    private final String text;
    private final AtomicBoolean sent = new AtomicBoolean();

    public ServerNoticeListener(ChatBridge bridge, String text) {
        this.bridge = bridge;
        this.text = text;
    }

    @Override
    public void onReady(ReadyEvent event) {
        if (!sent.compareAndSet(false, true)) return;
        // Read at this moment, so a switch changed while the bot was connecting is respected.
        if (bridge.relays(BridgeEvent.SERVER)) bridge.sendNotice(text, true);
    }
}
