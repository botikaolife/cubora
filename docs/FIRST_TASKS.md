# First tasks

Small tasks for new contributors. [FIRST_CONTRIBUTION.md](FIRST_CONTRIBUTION.md) explains how to send a change. Look at the open issues first, to see whether someone already has the task.

**Maintainer:** open an issue for a task before you share it, with the label `good first issue`, and remove tasks from this page when they are done.

## Translate, no Java needed

### Add a language

One task for each language: Hungarian (`hu`), Polish (`pl`), Brazilian Portuguese (`pt_br`), Italian (`it`), Dutch (`nl`), Turkish (`tr`), Russian (`ru`), Czech (`cs`), Romanian (`ro`), Swedish (`sv`), Japanese (`ja`), Simplified Chinese (`zh_cn`). Others are welcome too.

1. Copy `plugin/src/main/resources/lang/de.yml` to a file with your language's code in the same folder.
2. Change only the right side of each line. The left side is the English text and must stay exactly as it is.
3. Keep `{1}`, `{2}` and so on. They become names and numbers.
4. Add the code to `BUNDLED` in `plugin/src/main/java/com/mcserver/discordbot/game/lang/LanguageFiles.java`.
5. Update the list of languages in `docs/TRANSLATING.md`.

Done when: all 246 lines are translated. A test compares the file with the German one, so nothing can be missing.

### Check a language

One task each for German, Spanish and French. Nobody who grew up with them has read these files yet.

Done when: you have read the whole file in `plugin/src/main/resources/lang/` and fixed what sounds wrong. If everything is fine, say so in the issue.

## Test, no Java needed

### Try a version nobody has tried

One task for each: Paper 1.20.4, 1.20.6, 1.21.1, 1.21.4, 1.21.8, 26.1.1 and 26.2, and also Purpur and Pufferfish. Use a new test server.

1. Start the server with only Cubora and run `/minecord check`.
2. Try `/setup`, `/sethome`, `/home`, `/spawn` and `/settings`, then restart the server.
3. Look for `ERROR` in the console.

Done when: the version's line in [COMPATIBILITY.md](COMPATIBILITY.md) says what you tried and what happened. Open a bug report for each problem you find.

### Try the launcher on Windows or macOS

One task each for Windows 10, Windows 11, a Mac with an Apple chip and a Mac with Intel. An automatic test installs it and starts a server on each system, but no person has used it on Windows or a Mac yet.

Done when: you followed [LAUNCHER.md](LAUNCHER.md) from the download to joining your own server, and wrote in the issue what worked, what did not and which step was unclear.

## Write, no Java needed

### Add screenshots to the README

Good candidates: the `/settings` menu, the `/profiles` menu, a chest shop and a capture the flag arena. Show no real server address, no token, and no names of people who did not agree.

Done when: three or four small pictures are in `docs/images/` and in the README.

### Write a guide for Windows

Many server owners use Windows and have never built a project.

Done when: `INSTALL.md` has the steps for installing a JDK and Maven on Windows, building the plugin and finding the jar, and you followed them yourself on Windows.

### Write a guide for the first evening with friends

Done when: `docs/FRIENDS_SERVER.md` leads from an empty Paper server to a small private one: the `friends` profile, the whitelist, a warp and a first clan. Try every command yourself, and add the page to `docs/README.md`.

## Settings files, almost no Java

### Add a Discord server layout

A layout is a list of roles and channels that `/setup` on Discord can build. One task for each: `lifesteal`, `skyblock` and `roleplay`.

1. Copy `plugin/src/main/resources/themes/minimal.json` and change the id, the name, the roles and the channels.
2. Add the id to `BUNDLED` in `plugin/src/main/java/com/mcserver/discordbot/setup/ThemeLoader.java`.

Done when: `SetupTest` passes. It reads every layout and names mistakes.

### Add ready-made automations

`plugin/src/main/resources/custom/templates.yml` has examples that owners can copy, such as a welcome message. Ideas: a weekly treasure hunt reminder, a menu for a minigames server, a `/discord` command that shows the invite.

Done when: two or three new examples have an `about` line and `CustomFileTest` passes.

## Small Java tasks

### Write a funny twist

"Minecraft, but ..." is one file of 30 to 80 lines. Ideas that nobody has written yet: everyone's inventory is shuffled every five minutes, jumping makes you jump higher each time, looking at a creature makes it angry, it rains anvils, sprinting turns the ground into ice, every crafted thing is a random one.

Done when: [TWISTS.md](TWISTS.md) is followed, `TwistsTest` passes, and you played it on your own server for a few minutes.

### Let `!dice` on Discord roll `2d6`

`DiceCommand` only understands a number of sides and quietly rolls six when it gets something else. `/roll` in Minecraft already reads `2d6`, with the rules in `RoleplayRules`.

Done when: `!dice 2d6` and `!dice 20` both work, a wrong text gets a short explanation, and a test covers it.

### Send errors after a confirmation to the server log

When a confirmed action fails, `ConfirmManager` prints the error with `printStackTrace()`.

Done when: it uses the plugin's logger and says which kind of action failed. `DiscordBotPlugin` creates the class, so the logger can come from there.

### Test the AFK list

`AfkManager` has no tests.

Done when: tests show that a player can go AFK and come back, and that two Discord servers don't affect each other.

### Test jokes, quotes and memes

`RandomContent` has no tests.

Done when: a test asks for each kind many times and never gets an empty text or one longer than Discord allows in an embed description (4096 characters).

### Test rock-paper-scissors

`RpsCommand` decides the winner in the middle of its Discord code.

Done when: the rule is a small method of its own, and a test covers all nine combinations.
