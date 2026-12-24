package com.mcserver.discordbot.game.doctor;

import com.mcserver.discordbot.game.hook.HooksWiring;
import com.mcserver.discordbot.game.util.Durations;

import java.util.ArrayList;
import java.util.List;

/** Turns what is known about the server into a list of what is fine and what to fix. Pure. */
public final class Checkup {

    public enum Level { GOOD, NOTE, FIX }

    /** @param fix what to do about it; empty when nothing */
    public record Finding(Level level, String text, String fix) { }

    /** The Discord bot as the plugin sees it. */
    public enum Bot { NO_TOKEN, CONNECTING, NO_SERVER, CONNECTED }

    /**
     * @param lastBackup epoch seconds of the newest backup, or 0
     * @param databaseProblem what SQLite says is wrong, or null
     * @param failed modules that are on but could not start, with the reason
     */
    public record Facts(String version, String game, int java, Bot bot, boolean tokenReadable, boolean onlineMode, boolean behindProxy, boolean passwords, boolean backupsOn, long lastBackup,
                        String databaseProblem, long freeMb, long maxMemoryMb, int operators, boolean setupDone, boolean consoleFromDiscord, List<String> failed,
                        List<HooksWiring.State> plugins, List<String> rivals, long now) { }

    /** Every Minecraft version a jar was started on. The newest is still an early build. */
    public static final List<String> TESTED = List.of("1.20.1", "1.21.11", "26.3");
    public static final String EARLY = "26.4.1";

    private static final int MIN_JAVA = 17;
    private static final long LOW_DISK_MB = 2048;
    private static final long LOW_MEMORY_MB = 1500;
    private static final long OLD_BACKUP_SECONDS = 7 * 86_400;
    private static final int MANY_OPERATORS = 3;

    private Checkup() { }

    public static List<Finding> of(Facts f) {
        List<Finding> out = new ArrayList<>();
        if (f.java < MIN_JAVA) fix(out, "Java " + f.java + " is too old.", "Install Java 17 or newer, the version your Minecraft version asks for.");
        version(out, f.game);
        if (f.version.endsWith("-SNAPSHOT")) note(out, "This is a development build of Cubora (" + f.version + ").", "Use a released version on a server that people play on.");
        switch (f.bot) {
            case NO_TOKEN -> note(out, "The Discord bot is off: there is no token.", "To use it, follow INSTALL.md. Minecraft features work without it.");
            case CONNECTING -> fix(out, "The Discord bot is not connected.", "Wait a minute and check again. If it stays, the console says why, for example a wrong token or a missing intent.");
            case NO_SERVER -> fix(out, "The Discord bot is connected but in no Discord server.", "Invite it: INSTALL.md shows how.");
            case CONNECTED -> good(out, "The Discord bot is connected.");
        }
        if (f.tokenReadable) fix(out, "Everyone with an account on this machine can read the bot token in config.yml.", "Run chmod 600 on config.yml, or use the environment variable CUBORA_TOKEN.");
        if (f.onlineMode) good(out, "Minecraft accounts are checked (online-mode).");
        else if (f.behindProxy) note(out, "Accounts are checked by your proxy, not here.", "Make sure nobody can reach this server without going through the proxy.");
        else if (f.passwords) good(out, "Minecraft accounts are not checked (online-mode is false), but everyone logs in with a password.");
        else fix(out, "Minecraft accounts are not checked (online-mode is false), so anyone can join as an operator.", "Set online-mode=true in server.properties, switch on password login (/settings set login.enabled on), or put a proxy in front that checks.");
        backups(out, f);
        if (f.databaseProblem == null) good(out, "The database is healthy.");
        else fix(out, "The database has a problem: " + f.databaseProblem + ".", "Stop the server, keep a copy of plugins/Cubora and restore a backup.");
        if (f.freeMb < LOW_DISK_MB) fix(out, "Only " + f.freeMb + " MB of disk space is left.", "Make room. A full disk damages worlds.");
        if (f.maxMemoryMb < LOW_MEMORY_MB) note(out, "The server may use only " + f.maxMemoryMb + " MB of memory.", "Give it 2 GB or more with -Xmx when it lags.");
        if (f.operators > MANY_OPERATORS) note(out, f.operators + " players are operators and may do everything.", "Give staff only what they need: docs/PERMISSIONS.md.");
        if (f.consoleFromDiscord) note(out, "Owners can run console commands from Discord.", "Switch off server-admin.allow-console when you don't use it.");
        if (!f.setupDone) note(out, "The setup was not finished.", "Run /setup.");
        for (String m : f.failed) fix(out, "A feature could not start: " + m + ".", "The console says more. /settings shows the switch.");
        for (HooksWiring.State p : f.plugins) {
            if (p.found() == null) {
                if (p.on()) note(out, p.title() + " is switched on in Cubora but not on this server.", "Install it, or: /settings set " + p.id() + ".enabled off");
            } else if (!p.on()) note(out, p.found() + " is here but Cubora does not use it.", "/settings set " + p.id() + ".enabled on");
            else if (p.connected()) good(out, "Connected to " + p.found() + ".");
            else fix(out, p.problem() == null ? p.found() + " is not running." : p.problem() + ".", "Update both plugins, or: /settings set " + p.id() + ".enabled off");
        }
        for (String r : f.rivals) note(out, r + " has some of the same commands as Cubora.", "Switch off what you don't want twice: /settings, or write /cubora:home for Cubora's. To move over: /settings set datamove.enabled on");
        return out;
    }

    private static void version(List<Finding> out, String game) {
        if (TESTED.contains(game)) good(out, "Minecraft " + game + " is a tested version.");
        else if (EARLY.equals(game)) note(out, "Paper for Minecraft " + game + " is still an early build.", "Keep good backups.");
        else if (compare(game, TESTED.get(0)) < 0) fix(out, "Minecraft " + game + " is older than Cubora supports.", "Use Paper " + TESTED.get(0) + " or newer.");
        else note(out, "Cubora was not tested on Minecraft " + game + ".", "It should work. docs/COMPATIBILITY.md lists the tested versions.");
    }

    private static void backups(List<Finding> out, Facts f) {
        if (!f.backupsOn) {
            note(out, "Cubora makes no backups.", "/settings set backups.enabled on, unless your host or another plugin makes them.");
            return;
        }
        if (f.lastBackup == 0) note(out, "There is no backup yet.", "/backup create makes one.");
        else if (f.now - f.lastBackup > OLD_BACKUP_SECONDS) fix(out, "The last backup is " + Durations.format(f.now - f.lastBackup) + " old.", "/backup create makes one. Check backups.every-hours in /settings.");
        else good(out, "The last backup is " + Durations.format(f.now - f.lastBackup) + " old.");
    }

    /** Compares versions such as 1.20.1 and 26.3 number by number. */
    static int compare(String a, String b) {
        String[] x = a.split("[^0-9]+");
        String[] y = b.split("[^0-9]+");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int c = Integer.compare(number(x, i), number(y, i));
            if (c != 0) return c;
        }
        return 0;
    }

    private static int number(String[] parts, int i) {
        return i < parts.length && parts[i].matches("\\d{1,8}") ? Integer.parseInt(parts[i]) : 0;
    }

    private static void good(List<Finding> out, String text) {
        out.add(new Finding(Level.GOOD, text, ""));
    }

    private static void note(List<Finding> out, String text, String fix) {
        out.add(new Finding(Level.NOTE, text, fix));
    }

    private static void fix(List<Finding> out, String text, String fix) {
        out.add(new Finding(Level.FIX, text, fix));
    }
}
