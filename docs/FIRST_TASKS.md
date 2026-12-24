# First tasks

Small tasks for new contributors. **One task is one pull request**, and most are one file. [FIRST_CONTRIBUTION.md](FIRST_CONTRIBUTION.md) explains how to send one. An idea that is not here? See [IDEAS.md](IDEAS.md).

**Take a task:** look at the [open issues](https://github.com/botikaolife/minecord/issues) for its code (such as `L1`). If nobody has it, open an issue called like that and write that you are doing it.

| You know | Look at |
|---|---|
| A language other than English | [Translate](#translate) |
| How to play Minecraft | [Test](#test), [Try the Discord bot](#try-the-discord-bot) |
| How to write | [Guides](#guides) |
| A little about editing files | [One-file additions](#one-file-additions) |
| Some Java or JavaScript | [Java](#java) |

**Maintainer:** remove a task from this page when it is done. An issue for it gets the label `good first issue`.

## Translate

No Java needed, except for one line at the end.

### Add a language

1. Copy `plugin/src/main/resources/lang/de.yml` to a file with your language's code in the same folder.
2. Change only the right side of each line. The left side is the English text and must stay exactly as it is.
3. Keep `{1}`, `{2}` and so on. They become names and numbers.
4. Add the code to `BUNDLED` in `plugin/src/main/java/com/mcserver/discordbot/game/lang/LanguageFiles.java`.
5. Update the list of languages in [TRANSLATING.md](TRANSLATING.md).

Done when: every line of `de.yml` has its translation in your file, and the tests pass.

| Task | Language | File |
|---|---|---|
| L1 | Hungarian | `hu.yml` |
| L2 | Polish | `pl.yml` |
| L3 | Brazilian Portuguese | `pt_br.yml` |
| L4 | Italian | `it.yml` |
| L5 | Dutch | `nl.yml` |
| L6 | Turkish | `tr.yml` |
| L7 | Russian | `ru.yml` |
| L8 | Ukrainian | `uk.yml` |
| L9 | Czech | `cs.yml` |
| L10 | Romanian | `ro.yml` |
| L11 | Swedish | `sv.yml` |
| L12 | Japanese | `ja.yml` |
| L13 | Korean | `ko.yml` |
| L14 | Simplified Chinese | `zh_cn.yml` |

### Check a language

Nobody who grew up with these has read them yet. Done when: you read the whole file and fixed what sounds wrong. If all is fine, say so in the issue.

| Task | File in `plugin/src/main/resources/lang/` |
|---|---|
| L20 | `de.yml` (German) |
| L21 | `es.yml` (Spanish) |
| L22 | `fr.yml` (French) |

## Test

No Java needed. Use a new test server, not one you care about. A report that says "everything worked" is worth as much as a bug.

### A Minecraft version

Put only Cubora on a new server, run `/minecord check`, try `/setup`, `/sethome`, `/home`, `/spawn` and `/settings`, restart, and look for `ERROR` in the console. Done when: the version's line in [COMPATIBILITY.md](COMPATIBILITY.md) says what you tried and what happened.

| Task | Server |
|---|---|
| V1 | Paper 1.20.4 |
| V2 | Paper 1.20.6 |
| V3 | Paper 1.21.1 |
| V4 | Paper 1.21.4 |
| V5 | Paper 1.21.8 |
| V6 | Paper 26.1.1 |
| V7 | Paper 26.2 |
| V8 | Purpur (latest) |
| V9 | Pufferfish (latest) |

### The launcher

Follow [LAUNCHER.md](LAUNCHER.md) from the download to joining your own server. Done when: the issue says your system, what worked, what did not, and which step was unclear.

| Task | Try this |
|---|---|
| A1 | Windows 10 |
| A2 | Windows 11 |
| A3 | Ubuntu |
| A4 | Linux Mint |
| A5 | Another Linux, with the AppImage |
| A6 | **Bring in a server you already have**, with a real old server (keep a copy) |
| A7 | The **Plugins** page with three plugins you like |
| A8 | The **Worlds** page: add, rename and take off a world, and use the buttons |

A6 to A8 are newer than the released beta: build the launcher from the source ([`launcher/README.md`](../launcher/README.md)), or wait for the next release.

### With real people

These were played by scripted test players only. Done when: you played at least 20 minutes with a friend and wrote what broke, felt wrong or was confusing.

| Task | Play this | How |
|---|---|---|
| P1 | Manhunt | [TWISTS.md](TWISTS.md) |
| P2 | Fun worlds: try five twists | [TWISTS.md](TWISTS.md) |
| P3 | The hub and endless parkour | `/hub` |
| P4 | Capture the flag and spleef | `/minigames` |
| P5 | Survival, Lifesteal and Skyblock on one server | [WORLDS.md](WORLDS.md) |
| P6 | Claims, chest shops and the auction house with two players | `/help` |
| P7 | The troll commands | `/troll` |

Modules that are off are switched on on the launcher's **Features** page or with `/settings`.

## Try the Discord bot

The most useful help right now: the Discord features have automatic tests, but have not been tried with a real bot. Use a new, empty Discord server and your own bot ([INSTALL.md](../INSTALL.md)). **Never show your token in a screenshot or log.** Done when: the issue says what you did and what the bot did.

| Task | Try this |
|---|---|
| D1 | `/setup` with two different themes |
| D2 | The chat bridge both ways, with a picture from Discord |
| D3 | `/link` between Minecraft and Discord, then a linked rank in game |
| D4 | Open, answer and close a ticket |
| D5 | Start and finish a giveaway |
| D6 | Turn the welcome picture on and join with a second account |
| D7 | Role menus and verification with a second account |
| D8 | Restart the Minecraft server twice and check that the bot still answers |

## Guides

No Java needed.

| Task | Write | Done when |
|---|---|---|
| G1 | Small pictures of the `/settings` and `/profiles` menus, a chest shop and a capture the flag arena | Three or four pictures are in `docs/images/` and the README. No server address, token or name of someone who did not agree |
| G2 | Build the plugin on Windows | [INSTALL.md](../INSTALL.md) has the steps for installing a JDK and Maven on Windows, and you followed them yourself |
| G3 | The first evening with friends | `docs/FRIENDS_SERVER.md` leads from the download to friends joining, with a warp and a first clan, and is listed in [docs/README.md](README.md) |
| G4 | Create the Discord bot, with pictures | [INSTALL.md](../INSTALL.md) shows each step, with no token visible |
| G5 | Five questions people will ask | Five entries with tested answers are in [TROUBLESHOOTING.md](TROUBLESHOOTING.md) |
| G6 | Check the shader guide | You followed [SHADERS.md](SHADERS.md) and fixed what was wrong or unclear |
| G7 | Check the guide for your first contribution | A first-timer followed [FIRST_CONTRIBUTION.md](FIRST_CONTRIBUTION.md) and fixed the step they got stuck on |

## One-file additions

Each of these is a small piece that stands on its own.

### A Discord theme

One JSON file, no Java: emojis, names and colours of the server that `/setup` builds. Follow [DISCORD_THEMES.md](DISCORD_THEMES.md). Done when: `BlueprintTest` and `SetupScreensTest` pass.

| Task | Theme |
|---|---|
| T1 | Ocean |
| T2 | Skyblock |
| T3 | Space station |
| T4 | Lifesteal |
| T5 | Roleplay tavern |
| T6 | Desert temple |
| T7 | Cherry blossom |
| T8 | Winter |

Your own theme idea works too.

### A ready-made automation, command or menu

Owners copy these from `plugin/src/main/resources/custom/templates.yml`. Done when: your example has an `about` line and `CustomFileTest` passes.

| Task | Example |
|---|---|
| M1 | A weekly treasure hunt reminder |
| M2 | A menu for a minigames server |
| M3 | A `/discord` command that shows the invite |
| M4 | A `/rules` menu |
| M5 | A message when someone reaches 100 hours of play |
| M6 | A night-time warning to sleep or hide |

### A funny twist

"Minecraft, but ..." is one class of 30 to 80 lines. Follow **Write your own twist** in [TWISTS.md](TWISTS.md). Done when: `TwistsTest` passes and you played it for a few minutes.

| Task | Minecraft, but ... |
|---|---|
| W1 | your inventory is shuffled every five minutes |
| W2 | every jump makes you jump higher |
| W3 | looking at a creature makes it angry |
| W4 | anvils rain from the sky |
| W5 | sprinting turns the ground into ice |
| W6 | everything you craft becomes a random item |
| W7 | you glow, and so does everything else |
| W8 | you can only see a few blocks far |
| W9 | every hit throws you far away |
| W10 | eating gives a random effect |

### Smaller additions

| Task | Add | Where | Done when |
|---|---|---|---|
| S1 | A scary sound for `/troll <player> sound` | `SOUNDS` in `game/troll/TrollModule.java`. `Map.of` holds ten; use `Map.ofEntries` for more | You heard it in game |
| S2 | A tune for `/troll <player> song`, old enough to belong to everyone | `game/troll/Tune.java` | `TrollTest` passes and you heard it |
| S3 | A new prank that damages, gives and takes nothing | `game/troll/Prank.java` and `TrollModule.java` | It has its own switch and you tried it |
| S4 | A style for the welcome picture, such as snow or ocean | `STYLES` and `style()` in `community/WelcomePicture.java` | `WelcomePictureTest` passes and you looked at the picture |
| S5 | A hosting provider that accepts your own `.jar` | [`launcher/src/main/core/hosts.js`](../launcher/src/main/core/hosts.js) | The pull request links the provider's page that says so, and you say whether you tried it |
| S6 | A sound people can record, such as a parrot or a fox | [`launcher/src/main/core/sound-list.json`](../launcher/src/main/core/sound-list.json), see [SOUNDS.md](SOUNDS.md) | `npm test` passes and you heard your recording in the game |

The Java paths start at `plugin/src/main/java/com/mcserver/discordbot/`.

## Java

Small changes for someone who knows a little Java. Run `mvn -B -q verify` in `plugin/`.

| Task | Change | Done when |
|---|---|---|
| J1 | Let `!dice` on Discord roll `2d6`. `DiceCommand` quietly rolls six for text it does not understand. `/roll` in Minecraft already reads `2d6`, with the rules in `RoleplayRules` | `!dice 2d6` and `!dice 20` work, wrong text gets a short explanation, and a test covers it |
| J2 | `ConfirmManager` prints a failed action with `printStackTrace()` | It uses the plugin's logger and says which kind of action failed |
| J3 | The same in `Database.async` | A failure is logged by the plugin's logger |
| J4 | The same for text commands in `MessageListener` | The log names the command |
| J5 | The same for slash commands and buttons in `SlashCommandListener` | The log names the command |
| J6 | Test `AfkManager` | A player can go AFK and come back, and two Discord servers don't affect each other |
| J7 | Test `RandomContent` | Every joke, quote and meme is checked: not empty, at most 4096 characters |
| J8 | Test rock-paper-scissors. First move the rule in `RpsCommand` into a small method | All nine combinations are tested |
| J9 | Test `Region` in `game/arena` | Edges, corners and another world are covered |
