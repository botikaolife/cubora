package com.mcserver.discordbot.game.ops;

import java.io.IOException;
import java.net.InetAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Turns an address into a mark that only says "the same as that one". The key is in a file of its own that is never in a
 * backup, so nobody can work the addresses out from the database or a copy of it.
 */
final class AddressMarks {

    static final String KEY_FILE = "address.key";

    private final Path file;
    private byte[] key;

    AddressMarks(Path data) {
        this.file = data.resolve(KEY_FILE);
    }

    /** Null for an address inside the own network: behind a proxy everybody would have it. */
    synchronized String mark(InetAddress address) throws IOException {
        if (address == null || address.isLoopbackAddress() || address.isSiteLocalAddress() || address.isLinkLocalAddress() || address.isAnyLocalAddress()) return null;
        if (key == null) key = read();
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(address.getAddress()), 0, 16);
        } catch (GeneralSecurityException e) {
            throw new IOException(e);
        }
    }

    private byte[] read() throws IOException {
        if (Files.isRegularFile(file)) {
            try {
                byte[] old = HexFormat.of().parseHex(Files.readString(file).strip());
                if (old.length == 32) return old;
            } catch (IllegalArgumentException e) {
                // Not a key any more. A new one only means that older marks no longer match.
            }
        }
        byte[] fresh = new byte[32];
        new SecureRandom().nextBytes(fresh);
        Files.writeString(file, HexFormat.of().formatHex(fresh));
        FileAccess.ownerOnly(file);
        return fresh;
    }
}
