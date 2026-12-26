package com.mcserver.discordbot.setup;

import com.mcserver.discordbot.settings.ModuleManager;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.utils.data.DataArray;
import net.dv8tion.jda.api.utils.data.DataObject;

import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * {@code /setup} for the launcher and the game: the same questions, preview and build, asked through
 * {@code /settings discord}. docs/SETTINGS.md describes the format. Reads and writes the database, so it stays off the
 * main thread.
 */
public final class SetupRemote {

    private final SetupRunner runner;

    public SetupRemote(SetupRunner runner) {
        this.runner = runner;
    }

    /** @param answers {@code audience=friends;size=small;uses=bridge,voice;look=classic;names=new}; what is left out is as it was */
    private SetupSession session(Guild guild, String answers) {
        SetupChoices saved = runner.service().choices(guild.getId());
        SetupSession session = new SetupSession("remote", guild.getId(), saved);
        Map<String, String> given = new HashMap<>();
        for (String one : answers.split(";")) {
            int eq = one.indexOf('=');
            if (eq > 0) given.put(one.substring(0, eq).strip(), one.substring(eq + 1).strip());
        }
        SetupChoices choices = session.choices;
        for (Blueprint.Audience a : Blueprint.Audience.values()) if (a.key().equals(given.get("audience"))) choices = choices.withAudience(a);
        for (Blueprint.Size z : Blueprint.Size.values()) if (z.key().equals(given.get("size"))) choices = choices.withSize(z);
        if (given.containsKey("uses")) choices = choices.withUses(Arrays.asList(given.get("uses").split(",")));
        if (given.containsKey("look")) choices = choices.withLook(given.get("look"));
        session.choices = choices;
        if (given.containsKey("names")) session.restyleFound = given.get("names").equals("new");
        return session;
    }

    /** The questions, the answers and what a build would do now. */
    public DataObject json(Guild guild, String answers) {
        SetupSession session = session(guild, answers);
        SetupChoices c = session.choices;
        DataObject out = DataObject.empty().put("id", guild.getId()).put("built", runner.service().isConfigured(guild.getId()))
                .put("choices", DataObject.empty().put("audience", c.audience().key()).put("size", c.size().key())
                        .put("uses", DataArray.fromCollection(c.uses())).put("look", c.look()).put("names", session.restyleFound ? "new" : "keep"))
                .put("address", runner.service().address(guild.getId()));
        DataArray audiences = DataArray.empty();
        for (Blueprint.Audience a : Blueprint.Audience.values()) audiences.add(question(a.key(), a.emoji(), a.label(), a.about()).put("uses", DataArray.fromCollection(a.usualUses())));
        DataArray sizes = DataArray.empty();
        for (Blueprint.Size z : Blueprint.Size.values()) sizes.add(question(z.key(), z.emoji(), z.label(), z.about()));
        DataArray uses = DataArray.empty();
        for (Blueprint.Use u : Blueprint.USES) uses.add(question(u.key(), u.emoji(), u.label(), u.about()));
        DataArray looks = DataArray.empty();
        for (Look look : runner.library().looks()) looks.add(DataObject.empty().put("id", look.id()).put("name", look.name()).put("sample", Blueprint.sample(look)));
        for (Theme layout : runner.library().layouts()) looks.add(DataObject.empty().put("id", layout.id()).put("name", layout.name()).put("sample", layout.name()));
        out.put("audiences", audiences).put("sizes", sizes).put("uses", uses).put("looks", looks);

        DataArray plan = DataArray.empty();
        DataArray old = DataArray.empty();
        DataArray problems = DataArray.empty();
        try {
            SetupRunner.Draft draft = runner.draft(guild, session.order());
            for (SetupPlanner.Item item : draft.plan().items()) {
                plan.add(DataObject.empty().put("type", item.type().name().toLowerCase(java.util.Locale.ROOT)).put("name", item.shownName())
                        .put("does", item.restyled() ? "rename" : item.exists() ? "keep" : "new").put("was", item.match() == null ? "" : item.match().currentName()));
            }
            for (OldThings.Old one : draft.old()) old.add(DataObject.empty().put("id", one.id()).put("kind", one.kind()).put("name", one.name()));
            draft.problems().forEach(problems::add);
        } catch (IllegalArgumentException e) {
            problems.add(e.getMessage());
        }
        out.put("plan", plan).put("old", old).put("problems", problems).put("working", runner.progress(guild.getId()));
        MessageEmbed last = runner.last(guild.getId());
        if (last != null) {
            DataArray fields = DataArray.empty();
            for (MessageEmbed.Field f : last.getFields()) fields.add(DataObject.empty().put("name", f.getName()).put("text", f.getValue()));
            out.put("last", DataObject.empty().put("title", last.getTitle()).put("text", last.getDescription()).put("fields", fields));
        }
        return out;
    }

    private static DataObject question(String key, String emoji, String label, String about) {
        return DataObject.empty().put("key", key).put("emoji", emoji).put("label", label).put("about", about);
    }

    /** Starts a build. @param delete ids from the list of old things that the user agreed to delete */
    public ModuleManager.Result build(Guild guild, String answers, Collection<String> delete, String actorId) {
        SetupSession session = session(guild, answers);
        SetupRunner.Draft draft;
        try {
            session.delete = Set.copyOf(delete);
            draft = runner.draft(guild, session.order());
        } catch (IllegalArgumentException e) {
            return new ModuleManager.Result(false, e.getMessage());
        }
        if (!draft.ready()) return new ModuleManager.Result(false, String.join(" ", draft.problems()));
        Set<String> known = draft.old().stream().map(OldThings.Old::id).collect(Collectors.toSet());
        if (!known.containsAll(session.delete)) return new ModuleManager.Result(false, "The Discord server has changed meanwhile. Look at the list again.");
        return runner.start(guild, session.order(), actorId, line -> { }, (summary, result) -> { })
                ? new ModuleManager.Result(true, "Building " + guild.getName() + ".")
                : new ModuleManager.Result(false, "This Discord server is being built right now.");
    }

    /** What a build would do, in one sentence for the game. */
    public String inWords(Guild guild) {
        SetupPlanner.Plan plan = runner.draft(guild, session(guild, "").order()).plan();
        return guild.getName() + ": " + plan.toCreate() + " new, " + plan.restyled() + " get a new name, " + plan.reused() + " stay as they are. Nothing is deleted.";
    }

    public ModuleManager.Result post(Guild guild, String part, String channelId, String actorId) {
        TextChannel channel = guild.getTextChannelById(channelId);
        if (!SetupContent.PARTS.contains(part)) return new ModuleManager.Result(false, "Choose one of: " + String.join(", ", SetupContent.PARTS) + ".");
        if (channel == null || !channel.canTalk()) return new ModuleManager.Result(false, "The bot can't write in that channel.");
        runner.repost(guild, part, channel, actorId);
        return new ModuleManager.Result(true, "Posted in #" + channel.getName() + ".");
    }

    public ModuleManager.Result address(Guild guild, String text, String actorId) {
        String problem = runner.address(guild, text, actorId);
        return problem != null ? new ModuleManager.Result(false, problem)
                : new ModuleManager.Result(true, text.isBlank() ? "The address is gone from Discord." : "Server address: " + text.strip() + ".");
    }

    public void addressFromLauncher(List<Guild> guilds, String address, String bedrock) {
        if (address.isEmpty() || ServerAddress.problem(address) != null) return;
        String phones = ServerAddress.problem(bedrock) == null ? bedrock : "";
        runner.rememberLauncherAddress(address, phones);
        for (Guild guild : guilds) runner.addressFromLauncher(guild, address, phones);
    }
}
