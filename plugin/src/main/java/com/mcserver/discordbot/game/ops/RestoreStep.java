package com.mcserver.discordbot.game.ops;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.stream.Stream;

/**
 * Puts a restore that staff confirmed in place, before the plugin reads its config or opens the database. What was
 * there is moved aside, never deleted, and moved back when anything goes wrong.
 */
public final class RestoreStep {

    /** @param made when the backup was made @param aside the folder with what was there before */
    public record Done(String id, String by, long made, Path aside) { }

    private RestoreStep() { }

    /** @return what was restored, or null when nothing was waiting */
    public static Done apply(Path data, long now) throws IOException {
        Path from = data.resolve(BackupFiles.RESTORE);
        Properties p = BackupFiles.load(from.resolve(BackupFiles.READY));
        if (p == null) return null;
        Path aside = data.resolve(BackupFiles.BEFORE + BackupFiles.stamp(now));
        Files.createDirectories(aside);
        // The bot token is never in a backup, so the one in use stays.
        Path config = data.resolve("config.yml");
        Path restored = from.resolve("config.yml");
        if (Files.isRegularFile(config) && Files.isRegularFile(restored)) Files.writeString(restored, BackupFiles.withTokenOf(Files.readString(restored), Files.readString(config)));
        List<Path> names;
        try (Stream<Path> s = Files.list(from)) {
            names = new ArrayList<>(s.map(Path::getFileName).filter(n -> !n.toString().equals(BackupFiles.READY)).toList());
        }
        // The files beside the old database belong to it: left behind, they would be read as part of the new one.
        List<Path> out = new ArrayList<>(names);
        for (String side : List.of("-wal", "-shm", "-journal")) out.add(Path.of(BackupFiles.DATABASE + side));
        List<Path> movedOut = new ArrayList<>();
        List<Path> movedIn = new ArrayList<>();
        try {
            for (Path n : out) {
                if (!Files.exists(data.resolve(n))) continue;
                Files.move(data.resolve(n), aside.resolve(n));
                movedOut.add(n);
            }
            for (Path n : names) {
                Files.move(from.resolve(n), data.resolve(n));
                movedIn.add(n);
            }
        } catch (IOException e) {
            for (Path n : movedIn) Files.move(data.resolve(n), from.resolve(n));
            for (Path n : movedOut) Files.move(aside.resolve(n), data.resolve(n));
            Files.deleteIfExists(from.resolve(BackupFiles.READY)); // not tried again at every start
            throw e;
        }
        BackupFiles.deleteTree(from);
        return new Done(p.getProperty("id"), p.getProperty("by", "?"), Long.parseLong(p.getProperty("made", "0")), aside);
    }
}
