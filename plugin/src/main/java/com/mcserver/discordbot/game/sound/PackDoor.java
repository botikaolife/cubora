package com.mcserver.discordbot.game.sound;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.ChannelFutureListener;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * Stands first on every new connection to the Minecraft port. A game that wants to play is let through at its first
 * bytes; a web request for the sound pack is answered here. So friends need no second port or address for the sounds.
 */
final class PackDoor extends ChannelInboundHandlerAdapter {

    private static final String START = "GET ";
    private static final int MAX_REQUEST = 8 * 1024;
    /** Longer than a slow line needs, so that nobody can keep connections open for ever. */
    private static final int MINUTES = 10;

    private final Supplier<SoundPack> pack;
    private ByteBuf held;
    private boolean web;
    private boolean answered;

    PackDoor(Supplier<SoundPack> pack) {
        this.pack = pack;
    }

    @Override
    public void channelRead(ChannelHandlerContext ctx, Object message) {
        if (!(message instanceof ByteBuf fresh)) {
            letThrough(ctx);
            ctx.fireChannelRead(message);
            return;
        }
        if (answered) {
            fresh.release();
            return;
        }
        held = held == null ? fresh : Unpooled.wrappedBuffer(held, fresh);
        if (!web) {
            // Minecraft's first packet has a zero as its second byte, so two bytes already tell them apart.
            for (int i = 0; i < Math.min(START.length(), held.readableBytes()); i++) {
                if (held.getByte(held.readerIndex() + i) != START.charAt(i)) {
                    letThrough(ctx);
                    return;
                }
            }
            if (held.readableBytes() < START.length()) return;
            web = true;
            // Minecraft would cut the line after 30 seconds without a word from the player's side.
            if (ctx.pipeline().get("timeout") != null) ctx.pipeline().remove("timeout");
            ctx.executor().schedule(() -> ctx.close(), MINUTES, TimeUnit.MINUTES);
        }
        String request = held.toString(StandardCharsets.ISO_8859_1);
        if (request.contains("\r\n\r\n")) answer(ctx, request);
        else if (request.length() > MAX_REQUEST) ctx.close();
    }

    private void answer(ChannelHandlerContext ctx, String request) {
        answered = true;
        drop();
        SoundPack now = pack.get();
        SoundPack found = now != null && now.isAskedFor(request) ? now : null;
        ByteBuf head = Unpooled.wrappedBuffer(SoundPack.head(found));
        ctx.writeAndFlush(found == null ? head : Unpooled.wrappedBuffer(head, Unpooled.wrappedBuffer(found.zip())))
                .addListener(ChannelFutureListener.CLOSE);
    }

    /** Steps aside for good and hands on what was held back. */
    private void letThrough(ChannelHandlerContext ctx) {
        ByteBuf first = held;
        held = null;
        ctx.pipeline().remove(this);
        if (first != null) ctx.fireChannelRead(first);
    }

    @Override
    public void channelInactive(ChannelHandlerContext ctx) {
        drop();
        ctx.fireChannelInactive();
    }

    @Override
    public void exceptionCaught(ChannelHandlerContext ctx, Throwable cause) {
        if (web) ctx.close(); // a player who left in the middle of the download
        else ctx.fireExceptionCaught(cause);
    }

    private void drop() {
        if (held != null) held.release();
        held = null;
    }
}
