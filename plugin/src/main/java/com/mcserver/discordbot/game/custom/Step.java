package com.mcserver.discordbot.game.custom;

import com.mcserver.discordbot.game.progress.RewardSpec;
import com.mcserver.discordbot.game.util.Durations;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;

/** One line under {@code do}, like {@code message &aWelcome, {player}!} or {@code reward MONEY 100}. Pure. */
public record Step(Kind kind, String text, long seconds, RewardSpec reward, String raw) {

    public enum Kind {
        MESSAGE(true, "tell the player: message &aHello, {player}!"),
        TITLE(true, "show a title, and a smaller line after |: title &6Welcome | &7Have fun"),
        ACTIONBAR(true, "show a line above the hotbar"),
        SOUND(true, "play a sound: sound entity.player.levelup"),
        MENU(true, "open one of your menus: menu server"),
        COMMAND(true, "the player runs a command, with their own permissions: command spawn"),
        REWARD(true, "give MONEY 100, ITEM DIAMOND 3, KEY common 1 or XP 50: reward MONEY 100"),
        BUNDLE(true, "give a reward bundle: bundle starter"),
        BROADCAST(false, "tell everyone online"),
        STAFF(false, "tell online staff"),
        DISCORD(false, "post in the Discord channel chosen with /automation setup on Discord"),
        ALERT(false, "post in the private Discord channel for staff"),
        CONSOLE(false, "the console runs a command; needs the module's console setting"),
        WAIT(false, "wait before the next step: wait 5s");

        /** Whether it is done to a player. */
        public final boolean player;
        public final String help;

        Kind(boolean player, String help) {
            this.player = player;
            this.help = help;
        }

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    public static final int MAX_STEPS = 30;
    public static final int MAX_LENGTH = 500;

    public static Step parse(String line, Trigger.Scope scope, Predicate<String> isItem) {
        String raw = line == null ? "" : line.strip();
        String[] w = raw.split("\\s+", 2);
        Kind kind = null;
        for (Kind k : Kind.values()) if (k.id().equalsIgnoreCase(w[0])) kind = k;
        if (kind == null) throw bad("\"" + w[0] + "\" is not a step. /automation help do lists them");
        String text = w.length > 1 ? w[1].strip() : "";
        if (text.isEmpty()) throw bad(kind.id() + " needs more: " + kind.help);
        if (text.length() > MAX_LENGTH) throw bad("a step can be at most " + MAX_LENGTH + " characters long");
        if (scope.gone() && kind.player && kind != Kind.REWARD && kind != Kind.BUNDLE) throw bad(kind.id() + " does not work here: the player has already left");
        for (String name : Template.names(text)) {
            if (!scope.names().contains(name)) throw bad("{" + name + "} is not known here. You can use " + String.join(", ", scope.names().stream().sorted().map(n -> "{" + n + "}").toList()));
            if (!scope.player() && !kind.player && kind != Kind.CONSOLE && Template.PLAYER.contains(name)) throw bad("{" + name + "} does not work in " + kind.id() + " here, because the rule is not about one player");
            if (kind == Kind.CONSOLE && Template.FREE_TEXT.contains(name)) throw bad("{" + name + "} can hold any text, so it is not allowed in a console command");
        }
        long seconds = 0;
        RewardSpec reward = null;
        switch (kind) {
            case WAIT -> {
                seconds = text.matches("\\d{1,4}[smh]") ? Durations.parseSeconds(text).orElse(0) : 0;
                if (seconds < 1 || seconds > 3600) throw bad("write a time from 1s to 1h, like wait 5s");
            }
            case REWARD -> {
                reward = RewardSpec.parse(text.split("\\s+"), 0, isItem);
                if (reward == null) throw bad("\"" + text + "\" is not a reward. Use MONEY 100, ITEM DIAMOND 3, KEY common 1 or XP 50");
            }
            case BUNDLE, MENU -> {
                text = text.toLowerCase(Locale.ROOT);
                if (!CustomFile.isId(text)) throw bad("\"" + text + "\" is not a name");
            }
            case SOUND -> {
                text = text.toLowerCase(Locale.ROOT);
                if (!text.matches("([a-z0-9_.-]+:)?[a-z0-9_./-]+")) throw bad("\"" + text + "\" is not a sound. Example: entity.player.levelup");
            }
            case COMMAND, CONSOLE -> {
                if (text.startsWith("/")) text = text.substring(1);
                // The command itself is fixed, so nobody can choose it with what they type.
                if (text.isBlank() || !Template.names(text.split("\\s+")[0]).isEmpty()) throw bad("write which command to run, like " + kind.id() + " spawn");
            }
            default -> { }
        }
        return new Step(kind, text, seconds, reward, raw);
    }

    public static List<Step> parseAll(List<String> lines, Trigger.Scope scope, Predicate<String> isItem) {
        if (lines.size() > MAX_STEPS) throw bad("it can have at most " + MAX_STEPS + " steps");
        List<Step> out = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            try {
                out.add(parse(lines.get(i), scope, isItem));
            } catch (IllegalArgumentException e) {
                throw bad("step " + (i + 1) + ": " + e.getMessage());
            }
        }
        return List.copyOf(out);
    }

    /** Whether a list of steps runs commands. Writing those needs an extra permission. */
    public static boolean runsCommands(List<Step> steps) {
        return steps.stream().anyMatch(s -> s.kind == Kind.COMMAND || s.kind == Kind.CONSOLE);
    }

    /** Whether the step is done once for each player, also when a rule is not about one. */
    public boolean perPlayer() {
        return kind.player || kind == Kind.CONSOLE && Template.usesPlayer(text);
    }

    private static IllegalArgumentException bad(String text) {
        return new IllegalArgumentException(text);
    }
}
