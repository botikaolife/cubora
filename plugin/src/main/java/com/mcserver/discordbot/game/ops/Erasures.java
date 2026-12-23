package com.mcserver.discordbot.game.ops;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.audit.AuditLog;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Carries out the deletions that staff approved, at the start of the server: nobody is online then and no module has old
 * data in memory. Who was deleted is noted by id in a file outside the backups, so that a restored backup does not bring
 * them back.
 */
public final class Erasures {

    static final String FILE = "deleted-people.txt";

    private Erasures() { }

    /**
     * @param approved whether approved requests are carried out: only while the privacy module is on
     * @param restored the restore of this start, or null
     */
    public static void run(Database db, Path data, AuditLog audit, boolean approved, RestoreStep.Done restored, long now, Consumer<String> log) throws IOException {
        Path file = data.resolve(FILE);
        PrivacyStore store = new PrivacyStore(db);
        if (restored != null) again(db, file, store, restored.made(), now, log);
        if (!approved) return;
        for (PrivacyStore.Request r : store.approvedDeletions()) {
            PersonalData.Person p = store.person(r);
            List<String> blockers = PersonalData.blockers(db, p);
            if (!blockers.isEmpty()) {
                store.reopen(r.id(), "Not deleted yet: " + String.join("; ", blockers));
                log.accept("Data request #" + r.id() + " waits again: " + String.join("; ", blockers));
                continue;
            }
            // Noted first: deleting twice does no harm, a deletion nobody knows of would be undone by a restore.
            note(file, now, p);
            int rows = PersonalData.erase(db, p);
            store.finished(r.id(), now);
            audit.write("minecord", "privacy.deleted", "request #" + r.id(), rows + " entries, approved by " + r.decidedBy(), now);
            log.accept("Data request #" + r.id() + " is done: " + rows + " entries were deleted or made anonymous.");
        }
    }

    private static void note(Path file, long now, PersonalData.Person p) throws IOException {
        boolean fresh = !Files.exists(file);
        Files.writeString(file, now + " " + (p.uuid() == null ? "-" : p.uuid()) + " " + (p.discordId().isEmpty() ? "-" : p.discordId()) + "\n", StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        if (fresh) FileAccess.ownerOnly(file);
    }

    /** Deletes again who was deleted after the backup was made. */
    private static void again(Database db, Path file, PrivacyStore store, long made, long now, Consumer<String> log) throws IOException {
        if (!Files.isRegularFile(file)) return;
        for (String line : Files.readAllLines(file)) {
            String[] w = line.strip().split(" ");
            if (w.length != 3 || !w[0].matches("\\d{1,18}") || Long.parseLong(w[0]) < made) continue;
            PersonalData.Person p;
            try {
                p = new PersonalData.Person(w[1].equals("-") ? null : UUID.fromString(w[1]), PersonalData.GHOST_NAME, w[2].equals("-") ? "" : w[2]);
            } catch (IllegalArgumentException e) {
                continue;
            }
            List<String> blockers = PersonalData.blockers(db, p);
            if (blockers.isEmpty()) {
                PersonalData.erase(db, p);
                store.forget(p);
                log.accept("Someone who had their data deleted was in the backup; it was deleted again.");
            } else {
                store.add("DELETE", p, "OPEN", "Was deleted before, and the restored backup brought it back. In the way: " + String.join("; ", blockers), now);
                log.accept("The restored backup brought back someone whose data was deleted. See /datarequests.");
            }
        }
    }
}
