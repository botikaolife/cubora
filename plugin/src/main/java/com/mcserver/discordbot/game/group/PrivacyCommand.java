package com.mcserver.discordbot.game.group;

import com.mcserver.discordbot.game.util.Msg;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;

/** The {@code privacy} part of /friend, /party and /clan: shows and changes the choices that belong there. */
public final class PrivacyCommand {

    private PrivacyCommand() { }

    /** {@code args} is the whole command: privacy [choice] [value]. With a single choice its name may be left out. */
    public static void run(Player p, Privacy privacy, String[] args, Privacy.Choice... choices) {
        Privacy.Choice choice = args.length > 1 ? pick(args[1], choices) : null;
        String value = args.length > 2 ? args[2] : "";
        if (choice == null && choices.length == 1 && args.length == 2) {
            choice = choices[0];
            value = args[1];
        }
        if (choice != null && privacy.set(p.getUniqueId(), choice, value)) {
            Msg.ok(p, choice.meaning() + ": " + value.toLowerCase(java.util.Locale.ROOT));
            return;
        }
        for (Privacy.Choice c : choices) {
            String name = choices.length == 1 ? "" : c.key() + " ";
            Msg.info(p, c.meaning() + ": §f" + privacy.get(p.getUniqueId(), c) + "§7 (change: privacy " + name + String.join("|", c.options()) + ")");
        }
    }

    private static Privacy.Choice pick(String key, Privacy.Choice[] from) {
        for (Privacy.Choice c : from) if (c.key().equalsIgnoreCase(key)) return c;
        return null;
    }

    public static List<String> complete(String[] args, Privacy.Choice... choices) {
        List<String> out = new ArrayList<>();
        if (args.length == 2 && choices.length == 1) out.addAll(choices[0].options());
        else if (args.length == 2) for (Privacy.Choice c : choices) out.add(c.key());
        else if (args.length == 3) {
            Privacy.Choice c = pick(args[1], choices);
            if (c != null) out.addAll(c.options());
        }
        return out;
    }
}
