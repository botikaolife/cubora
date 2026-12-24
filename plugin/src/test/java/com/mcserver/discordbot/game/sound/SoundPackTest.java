package com.mcserver.discordbot.game.sound;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SoundPackTest {

    @TempDir
    Path folder;

    private SoundPack pack() throws IOException {
        return SoundPack.read(zip("pack.mcmeta"));
    }

    private Path zip(String entry) throws IOException {
        Path file = folder.resolve("pack.zip");
        try (OutputStream out = Files.newOutputStream(file); ZipOutputStream zip = new ZipOutputStream(out)) {
            zip.putNextEntry(new ZipEntry(entry));
            zip.write("{}".getBytes(StandardCharsets.UTF_8));
        }
        return file;
    }

    @Test
    void onlyARealPackIsTaken() throws IOException {
        assertNull(SoundPack.read(folder.resolve("missing.zip")));
        assertThrows(IOException.class, () -> SoundPack.read(zip("something.txt")));
        Path broken = Files.writeString(folder.resolve("broken.zip"), "no zip");
        assertThrows(IOException.class, () -> SoundPack.read(broken));
        assertTrue(pack().path().matches("/cubora/[0-9a-f]{40}\\.zip"));
    }

    @Test
    void theAddressIsTheOneThePlayerJoinedWith() throws IOException {
        SoundPack pack = pack();
        assertEquals("http://play.example.com:25570" + pack.path(), pack.url(InetSocketAddress.createUnresolved("play.example.com.", 25570)));
        assertEquals("http://192.168.0.5:25565" + pack.path(), pack.url(InetSocketAddress.createUnresolved("192.168.0.5\0FML3\0", 25565)));
        assertEquals("http://[::1]:25565" + pack.path(), pack.url(InetSocketAddress.createUnresolved("::1", 25565)));
        assertNull(pack.url(null));
        assertNull(pack.url(InetSocketAddress.createUnresolved("a/b c", 25565)));
    }

    @Test
    void aWebRequestGetsThePackEvenInPieces() throws IOException {
        SoundPack pack = pack();
        EmbeddedChannel channel = new EmbeddedChannel(new PackDoor(() -> pack));
        String request = "GET " + pack.path() + " HTTP/1.1\r\nHost: x\r\n\r\n";
        for (String part : new String[] {"G", "ET", request.substring(3, 20), request.substring(20)}) {
            assertNull(channel.readOutbound());
            channel.writeInbound(Unpooled.copiedBuffer(part, StandardCharsets.US_ASCII));
        }
        ByteBuf answer = channel.readOutbound();
        byte[] all = new byte[answer.readableBytes()];
        answer.readBytes(all);
        byte[] zip = java.util.Arrays.copyOfRange(all, all.length - pack.zip().length, all.length);
        assertArrayEquals(pack.zip(), zip);
        assertTrue(new String(all, StandardCharsets.ISO_8859_1).startsWith("HTTP/1.1 200 OK\r\n"));
        assertNull(channel.readInbound());
        assertFalse(channel.isOpen());
    }

    @Test
    void anythingElseOnTheWebGetsNothing() throws IOException {
        SoundPack pack = pack();
        for (SoundPack now : new SoundPack[] {pack, null}) {
            EmbeddedChannel channel = new EmbeddedChannel(new PackDoor(() -> now));
            channel.writeInbound(Unpooled.copiedBuffer("GET /../config.yml HTTP/1.1\r\n\r\n", StandardCharsets.US_ASCII));
            ByteBuf answer = channel.readOutbound();
            assertTrue(answer.toString(StandardCharsets.US_ASCII).startsWith("HTTP/1.1 404"));
            assertFalse(channel.isOpen());
        }
    }

    @Test
    void theGameIsLetThroughUntouched() throws IOException {
        SoundPack pack = pack();
        // The second one is a handshake of 71 bytes, which starts with the same letter as a web request.
        for (byte[][] parts : new byte[][][] {{{16, 0, 1, 2}, {3}}, {{'G'}, {0, 5, 6}}, {{(byte) 0xFE, 1}, {9}}}) {
            EmbeddedChannel channel = new EmbeddedChannel(new PackDoor(() -> pack));
            ByteBuf sent = Unpooled.buffer();
            for (byte[] part : parts) {
                sent.writeBytes(part);
                channel.writeInbound(Unpooled.copiedBuffer(part));
            }
            ByteBuf got = Unpooled.buffer();
            for (ByteBuf one = channel.readInbound(); one != null; one = channel.readInbound()) got.writeBytes(one);
            assertEquals(sent, got);
            assertNull(channel.pipeline().get(PackDoor.class));
            assertTrue(channel.isOpen());
        }
    }
}
