package com.mcserver.discordbot.game.sound;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.zip.ZipFile;

/** The resource pack with the server's own sounds, kept in memory while it is handed out. */
public final class SoundPack {

    /** The launcher makes packs of a few MB. More than this would fill the memory of a small server. */
    static final long MAX = 64L * 1024 * 1024;

    private final byte[] zip;
    private final byte[] sha1;

    private SoundPack(byte[] zip) {
        this.zip = zip;
        try {
            this.sha1 = MessageDigest.getInstance("SHA-1").digest(zip);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e); // every Java has it
        }
    }

    /** Reads and checks the pack. Null when there is none. */
    public static SoundPack read(Path file) throws IOException {
        if (!Files.isRegularFile(file)) return null;
        if (Files.size(file) > MAX) throw new IOException("the pack is over " + MAX / 1024 / 1024 + " MB");
        try (ZipFile zip = new ZipFile(file.toFile())) {
            if (zip.getEntry("pack.mcmeta") == null) throw new IOException("there is no pack.mcmeta in it");
        }
        return new SoundPack(Files.readAllBytes(file));
    }

    public byte[] zip() {
        return zip;
    }

    public byte[] sha1() {
        return sha1;
    }

    public long kilobytes() {
        return Math.max(1, zip.length / 1024);
    }

    /** Where it is on this server. The checksum is in it, so a changed pack has another address. */
    public String path() {
        return "/cubora/" + HexFormat.of().formatHex(sha1) + ".zip";
    }

    /**
     * The address a player's game can fetch the pack from: the one it reached the server with, because the pack comes
     * through the same port. Null when the game did not say.
     */
    public String url(InetSocketAddress joined) {
        if (joined == null) return null;
        String host = joined.getHostString();
        int extra = host.indexOf('\0'); // modded games add their own marks after the name
        if (extra >= 0) host = host.substring(0, extra);
        while (host.endsWith(".")) host = host.substring(0, host.length() - 1);
        if (host.startsWith("[") && host.endsWith("]")) host = host.substring(1, host.length() - 1);
        if (!host.matches("[A-Za-z0-9._:%-]+")) return null;
        return "http://" + (host.contains(":") ? "[" + host + "]" : host) + ":" + joined.getPort() + path();
    }

    /** Whether a request, such as "GET /cubora/1234.zip HTTP/1.1", asks for this pack. */
    boolean isAskedFor(String request) {
        return request.startsWith("GET " + path() + " HTTP/1.");
    }

    /** The start of the answer to a request; {@code found} is null when there is nothing for it. */
    static byte[] head(SoundPack found) {
        String head = found != null
                ? "HTTP/1.1 200 OK\r\nContent-Type: application/zip\r\nContent-Length: " + found.zip.length
                : "HTTP/1.1 404 Not Found\r\nContent-Length: 0";
        return (head + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII);
    }
}
