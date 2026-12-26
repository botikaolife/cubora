# Changelog

## Unreleased

### Added
- New server: choose the main world (Survival, One Block, Manhunt, a Challenge and more), name it, turn everything on with one button, and choose the language players read.
- New challenges: Drops x100, Super luck, Start gift, Random item, Item hunt, Faster, Levels are hearts, One breaks them all, The world copies you, Bigger every minute, Crafted things explode, Random block gone and Mobs double.
- Keep inventory is asked in the setup, stands on top of the Features and Worlds pages, and has `/keepinventory`. New worlds take it over, also Skyblock and One Block.
- The Nether and the End can be closed, for the server or one world (`/nether`, `/end`).
- Gear that unlocks by day (`/unlocks`), off at first.
- `/settingvote` on Discord: members vote on keep inventory, the Nether, the End, PvP or gear by day.
- Skins on servers without a Microsoft account: players get the skin of the account with their name.
- Old combat without the attack cooldown, for the whole server or per world.
- One Block asks whether everyone shares one island or each player gets their own.
- The tab list can show only the players of your own world.
- "Get an address" and "Get a Bedrock address" buttons with the exact steps at playit.gg.
- "Control from your phone" on the Home page shows the QR code in one click.
- After building the Discord server, the launcher asks whether to delete or keep leftover channels, and the bot posts that the server is ready, with a feedback link.
- The bot shows "Playing Minecraft with Cubora" and the player count.
- "Support Cubora" on the Launcher page, and "Things you can try" pointing to the fun features.

### Changed
- "Chaos Modes" are now called "Challenges". They wait until someone starts them, explain themselves and begin in the morning. Several were reworked to be fairer.
- Password login uses `/register <password>` once and `/login <password>` after that.
- A newly made server starts by itself. The desktop widget is on by default on Windows.
- Home shows the IP and the Bedrock address with its port at the top, and the last five lines of the console. The widget shows the addresses too.
- Home and Share show that the world of a shared server is uploaded when you stop. The Share page and the invitation say step by step what your friend does.
- Discord: fewer channels, with greetings, joins and the server IP in general. Joins, deaths and advancements are coloured cards, chat lines say which world they came from, and notices are no longer silent. The Owner role is red.
- `/giveaway` is simpler, with `/giveaway help`.
- New plot worlds have bigger, adjustable plots, a narrower road, low walls and lamps. The lobby and the plots stay in daylight. The lobby is tidier.
- Downloads show how much has arrived and the time left. The tour is shorter, and deleting a server is clearer.
- The phone app uses the launcher's theme.

### Fixed
- Sharing a server on Google Drive could stop part way and never go on.
- Falling off a Skyblock or One Block island brings you back before the void hurts.
- AutoMod did nothing out of the box. It now starts with a word list. Staff are told why their message stayed, and can be checked too.
- When Discord asks the launcher to wait, it counts down and tries again by itself.

## [1.0.0-beta.7] - 2026-12-25

Take turns running the same server with friends, now with a Google sign-in. Still a **beta**: keep backups.

### Updating from beta 6
- Let the launcher update itself on the Launcher page. Your servers stay as they are.

### Added
- **Share with Google:** on the Share page, sign in once and invite a friend by email. The newest world then comes before a start and goes back after a stop by itself, on both computers. Cubora sees only the files it made or that you chose for it in your Google Drive.
- A small website with the privacy policy and terms: https://botikaolife.github.io/cubora/

## [1.0.0-beta.6] - 2026-12-25

Everything from the first long try of beta 5: an easier setup, joining that works the first time, and a better lobby and Discord bot. Still a **beta**: keep backups.

### Updating from beta 5
- Let the launcher update itself on the Launcher page, or download it once more and run it over the old one.
- A server you already have gets the new Cubora on the Updates page of the launcher, while the server is off. Make a backup first.

### Added
- Launcher: **a tour** of the pages, with Back, Next and Skip. It continues where you stopped and can be started again on the Launcher page.
- Setup: a **Server basics** step with Microsoft accounts, password login, phones and consoles, and how much memory the server gets, with an estimate of how many players that is enough for.
- Setup: plain survival can be **Normal, Hardcore or Lifesteal**, and changed later. **Bring your own world**, also later under Add a world. **All on** and **All off** for features.
- Home shows the last console lines and **how to join**: address, version, phones and consoles, and `localhost`, each with a copy button.
- **Remove a server from the list** and bring it back later, or **delete it** with its files, after showing its size and asking you to type `delete`.
- A message when players can join, and the time left for downloads and starts. The launcher can keep running in the tray.
- Sounds: **Record and play** says something to everyone on the server at once.
- Developer page: problem report without secrets, restart, versions, add a plugin, links for addons.
- Lobby: **launch pads**, speed 0 to 3, and figures for up to 16 game modes that appear by themselves.
- Skyblock: `/skillissue` gives lava, ice and a sapling when a generator went wrong. Settings for visitors and an ore generator.
- One Block: an own block for each player or one together. Manhunt: a time limit.
- Discord: a **console channel** (off, staff only or everyone; read only, addresses and passwords removed) and a live status message.
- Tickets open with a form. A player report asks for the name, the reason and proof.
- The one who makes the server gets an [Owner] rank where ranks are on (`groups.owner`).
- The Android app can look for an update.
- A translation can be **one file**, see docs/TRANSLATING.md.

### Changed
- The menu's groups start closed and slide open. The Discord bot is under Game.
- The Discord bot guide follows the pages of Discord, warns about the token, and the launcher makes the invite link.
- The Discord log is short, plain lines. Deletions and operator changes are red. Online, offline, join and leave messages are silent.
- The side panel has its own title, colour and lines, and shows no money in the lobby.
- Death Swap starts with `/twist start` or its button, counts down and needs two players.
- Explosions are off in creative worlds and plots until you switch them on.
- Servers share one address for friends. Paper is downloaded once for all servers.
- Share: shows who has the server and when it was last saved. Worlds are also saved while you play and after a crash, and if two people played separately you choose which world stays.

### Fixed
- The first join no longer throws players out: they are asked to wait until the worlds are built, and then arrive in the lobby.
- The address for friends no longer stays at "being made", also after it was deleted on playit.gg. A full playit.gg account is explained and can be cleared.
- Phones and consoles no longer jumps back to off while it downloads, and can be switched while the server runs.
- One Block no longer drops you into the void. Falling brings you back.
- "Open in the app" on a phone without the app downloads it instead of saying "item not found".
- A new server with the same bot takes over the Discord server that Cubora built before, and its status no longer stays offline.
- Players' heads show the skin of their name, also without Microsoft accounts.
- The Sounds page no longer breaks when players are online.

## [1.0.0-beta.5] - 2026-12-25

Your phone becomes the remote for your server. Still a **beta**: keep backups. [Everything Cubora can do](https://github.com/botikaolife/cubora#what-is-in-it) is on the front page.

### Updating from beta 4
- Download the launcher once more and run it over the old one, or let the launcher update itself on the Launcher page. Your servers stay as they are.

### Added
- Launcher: **phone control.** Under Server, Phone control, scan a code with an Android phone or an iPhone and it becomes a remote for your servers: start and stop, players, time, weather and rules, backups, Manhunt, and nearly every setting of the launcher. The server keeps running on the computer. Off until you switch it on.
- **From anywhere:** a second switch makes it work outside your home too, without an account or router settings. It goes through Cloudflare and ntfy.sh, and everything is locked between the phone and your computer.
- **Invite a friend to help:** a link that works once, for one server. You choose whether they can only help (start, stop, players, world, backup) or do everything.
- **Performance on the phone:** speed, processor, memory and players over the last two hours, and what each world costs.
- **Your own actions** on the phone: a name, a picture and up to ten things that happen one after the other. A restart with warnings, closing with warnings and clearing dropped items are there from the start.
- An **Android app** (`Cubora-Phone.apk`) for those who like one better than the page. On an iPhone, add the page to the home screen.
- See docs/LAUNCHER.md#phone-control.

## [1.0.0-beta.4] - 2026-12-24

Everything from the first tries of beta 3. Still a **beta**.

### Updating from beta 3
- **Back up your server first** (Backups page in the launcher). This version changes the database, so going back to beta 3 needs that backup.
- Download the launcher in full once more. From the next version on it can update itself and fetch only what changed.

### Added
- **Translate everything:** the launcher, the game and the Discord bot can each be translated. Every language is a folder in `translations/`, see docs/TRANSLATING.md.
- The launcher asks for your language at the first start and has a language list on the Launcher page.
- New setting `language.discord` for the language of the bot.
- The partial German, Spanish and French texts were removed. Cubora ships in English until complete translations arrive.
- **On-screen panel:** a small panel at the side of the screen under the name Cubora. You choose what is on it: name, rank, money, world, players online, ping. `/panel` hides it for one player.
- **Combat log protection:** leaving in the middle of a fight counts as dying, and nobody can teleport out of one.
- **Workstations by command:** `/craft`, `/anvil`, `/smithing`, `/stonecutter`, `/loom`, `/cartography`, `/grindstone`.
- Plot worlds made from now on have wider, paved paths with lamps.
- Launcher setup: pick any game modes, also without Survival; Factions is a world of its own; moderation is asked about; a walk through all settings is offered at the end.
- Launcher setup: it guesses how many players your computer can manage. Any higher number is allowed, with a warning.
- Launcher setup: Minecraft versions Paper has not finished show crossed out, free rewards have a group of their own, and the Discord step says what the bot is for and how to invite it.
- "Challenges" are now called **Chaos Modes**.
- Locked channels at the top show the address, the version, and how many are playing or **Offline**. Discord allows few renames, so the number changes at most every 10 minutes.
- The bot answers when someone asks for the IP or the version. It can be switched off per Discord server.
- First messages in the support and staff channels.
- Launcher: **phones and Windows (Bedrock edition) can join.** One switch under How friends join installs Geyser and Floodgate. On the same Wi-Fi that is all; from elsewhere you copy your settings from playit.gg once. Consoles can not type a server address and are not covered yet.
- Launcher: **updates without the full download.** On Windows and Linux the launcher can update itself and fetch only what changed. This works from the next version on.
- Launcher: the home page lists what is worth doing now, **Add a world** asks what should be in it (for example survival with Lifesteal hearts), and the Plugins page starts with adding your own.
- Launcher: each world's settings are split into tabs, "Take off the server" is now **Close this world**, tabs stand out more, and the Developer page is always there.
- Launcher: **let a friend run your server with just their email address.** They sign in with Google, choose the server, and press Start; the newest world travels by itself. It appears once the project is registered at Google.

### Changed
- Discord server: headings look like `-= SUPPORT =-`; the chat category is **Social** with an **announcements** channel that only the owner and admins write in; voice rooms are **Voice I, II, III**; there is no screenshots or coordinates channel any more. A server built before keeps its channels where they are.
- The bot's question after joining now points to the launcher.
- Tickets and their buttons look clearer, and building again puts the ticket buttons back if the channel has none.
- "Funny twists" are now **Chaos Modes**, with new ones: only one letter, say it and it's gone, the lava rises, grow as you mine. Swapped places is now Death swap with points. Whoever comes into an empty Chaos Modes world is asked what to play. Tiny players is one mode with a choice of legs.
- Removed: rising gravity, exploding mobs, surprise in the block, big and small mobs.
- New world kind **One Block** (module `oneblock`).
- Own sounds: choose the microphone, hear the sound in the game first, and `/sounds record` brings up the launcher's recording page on the host's computer.
- **Backpacks are now a double ender chest:** `/enderchest`, or a click on an ender chest block, opens the ender chest with 27 more slots. What was in a backpack is in the lower half; what a big backpack held beyond that is on `/enderchest 2`. Operators still use `/enderchest <player>`.
- **Clans are called Teams:** `/team` (`/clan` still works). Nothing is lost. Minecraft's own `/team add`, `modify` and so on keep working for operators.
- Closing a world moves its players out and keeps everyone away. The server's first world can be closed too, once another one is open.
- Going to the lobby from a creative, plot or Skyblock world no longer makes you wait.
- In the lobby, spawn protection no longer adds its own message on top of the lobby's protection.
- New hardcore, creative and plot worlds start without daily quests and crates, as they already did without kits and daily rewards.

## [1.0.0-beta.3] - 2026-12-24

Still a **beta**: keep backups.

This is what is new. [Everything Cubora can do](https://github.com/botikaolife/cubora#what-is-in-it) is on the front page.

### Updating from beta 1 or 2
- **With the launcher:** close it and run the new installer over the old one. At the next start your server gets the new plugin and everything moves along. A Discord bot token saved on Linux has to be entered once more.
- **At a hosting provider or on your own Paper server:** delete the plugin's old `.jar` file, then put `cubora.jar` in. [What moves and what to look at](https://github.com/botikaolife/cubora/blob/main/docs/UPGRADING.md#from-100-beta1-or-beta2).
- **If friends take turns** running the server, everyone needs the new launcher.

### 😂 Fun with friends
- **Mix challenges:** put several twists in one world, such as tiny players and a floor of lava. Tick them in `/twist` or on the launcher's Worlds page.
- **Two kinds of tiny:** small but quick, or with tiny legs that can't jump up a block.
- **Hide among the sheep** (`/sheep`): look like a sheep in a flock while a seeker looks for you.
- **Your own sounds, for each friend:** everyone can have their own ouch, death cry, munching and level cheer, in one world only if you like.
- **More pranks:** choose the sound or song, or let someone's things vanish for five seconds.

### 🌍 Worlds and lobby
- **A new arrival place in the lobby:** all figures stand in a half circle in front of you, with the endless parkour right there. New: a compass for the game modes, double jump and speed. An old village is built again; a copy stays in `plugins/Cubora/old-lobby`.
- **Start over:** a new map, or the same one untouched. The old map stays on the disk.
- **Bring your own spawn or lobby** from a `.schem` or `.nbt` file.
- **Spawn protection for each world,** and plain Minecraft for a survival world with one button.
- **Lifesteal and Hardcore can be on one server,** each in a world of its own.
- The player list shows who is in which game mode.
- In a new Skyblock world everyone starts on the same island. The Worlds page changes that.
- New Skyblock, hardcore, creative, plots and fun worlds start without the starter kit and the daily reward.

### 💬 Discord
- **Build your Discord server with a preview,** from the launcher, the game or `/setup`. The bot asks before it builds and deletes old channels only if you agree.
- **A new look:** channels are called `⨠「💬」general`, and choosing another style shows how it looks. Cozy Cottage, Royal Kingdom, Nether Fortress, Starlight End and Neon Arcade are gone.
- **More in every server:** memes, a tutorial, support, tickets with a button for each reason, a building voice room, and the ranks Moderator and VIP.
- **The address to join with is always visible,** and everyone gets a message when it changes.
- **Making a bot takes three steps,** and the launcher can change its name, pictures and settings, and write as the bot.
- The log no longer has every command and join, but making someone operator and the like.

### 🚀 Launcher
- **The home page is a dashboard:** players, speed, memory, processor, addresses, and what each world holds.
- **A clearer setup and a grouped menu:** Game, Friends and Server.
- **Password login** for servers with online mode off: everyone chooses a password at their first join. [How it works](https://github.com/botikaolife/cubora/blob/main/docs/LAUNCHER.md#online-mode-and-password-login).
- **When a port is taken,** Start offers to stop the other server or to use a free port.
- **Share and move is now Share,** simpler, and works while the server is on.
- **Three more themes:** ocean, nether, end.
- **The desktop widget stays above live wallpapers** on Windows, and shows lag and memory. The widget wallpapers of beta 2 are gone.

### 🛠️ Good for everyone
- **Everything has the new name:** the downloads, `cubora.jar`, `plugins/Cubora`, `/cubora`, `cubora.…` permissions, `%cubora_…%` placeholders and the plugin API.
- **New licence: AGPL, version 3 or later** (it was MIT). Whoever shares Cubora or a changed version of it, or lets others use a changed version over a network, gives the source code and keeps the credit. Beta 1 and 2 stay under MIT. See [NOTICE.md](https://github.com/botikaolife/cubora/blob/main/NOTICE.md).
- **Make your own addon:** [a short guide](https://github.com/botikaolife/cubora/blob/main/docs/ADDONS.md) and an example to copy.
- [Privacy](https://github.com/botikaolife/cubora/blob/main/docs/PRIVACY.md): what the app keeps, and who it talks to.

### Fixed
- A new server can be set up even when the Java download site (Adoptium) is down: the launcher then takes Java from Azul.
- Players no longer arrive in lava or water when a world's spawn is there.
- Player heads on Discord were often Steve.
- Whoever goes to another world leaves the line for a game, so its message goes away.
- A whitelist request is settled when the player gets in.

### Good to know
- **Not tried with a group of real players yet.** Building the Discord server was tried on a real one; the rest of the bot, such as chat both ways, tickets and linking, was not. Please [report](https://github.com/botikaolife/cubora/issues) what does not work.
- The launcher is not signed, so Windows shows a warning. Press **More info**, then **Run anyway**.
- There is no Mac download yet.

## [1.0.0-beta.2] - 2026-12-24

The launcher is a lot bigger. Still a **beta**: keep backups.

### The short version
- **Friends join with one address.** Press **Get an address** in the launcher.
- **A new server is plain Minecraft**, and you add what you like. Or make several worlds with a lobby, and several servers.
- **Fun worlds and Manhunt:** tiny players, random drops, a floor of lava, or hunters against runners.
- **Your own sounds:** record an oink, and every pig on the server sounds like you.
- **A simpler Discord bot:** a new `/setup`, one shared chat, and the bot works again after a restart.
- **Share a setup or a whole server** with a friend, or take turns running it.

### Updating from beta 1
Close the launcher and run the new installer over the old one. Servers, worlds and settings stay where they are. If the Discord bot does not answer, give its role **Administrator** on Discord and restart the server.

### Good to know
- **Not tried with a real Discord server or a group of real players yet.** The bot was tested against a stand-in, the game with scripted test players. Please [report](https://github.com/botikaolife/cubora/issues) what does not work.
- The address for friends was not tried with a real playit.gg account yet, and recording was not tried with a real microphone.
- The launcher is not signed with a paid certificate, so Windows shows a warning. Press **More info**, then **Run anyway**.
- The German, Spanish and French texts were not checked by native speakers.

### Changed
- The Discord bot is now invited with **Administrator**. Whoever has its token can do anything on that Discord server, so keep it secret.
- On Discord, `/link` is the one command for your account: `/account` and `/unlink` are now options of it. `/linkedrole` is hidden from members without Manage Server.
- The Discord library is updated to JDA 6.7.0, which handles the channels Discord has hidden from bots since 16 November 2026.
- The launcher no longer points to one hosting provider; it lists several.
- Discord `/setup` is new. It asks who the server is for, how many people there are and what you use, shows what it will build, and never deletes anything. Run it again whenever you want to change something. Everyone can see the screen, only an Administrator can press the buttons.
- General chat and Minecraft chat are now **one channel**. The bot finds yours, also when it is only called "chat", and you can pick another. Minecraft messages show the player's head and name; joins and deaths are small grey lines; a picture sent on Discord is a short `[picture]` in the game that opens on click.
- The five old Discord layouts are gone, and so is a layout saved with the old Customize screen. Channels that were already built stay.
- Launcher: a new server starts as **plain Minecraft** instead of a server style. In the setup you add groups of features, or single ones. The same groups are on the Features page.

### Added
- Launcher: a **Sounds** page. Play the sounds of the game yourself: record your oink and every pig on the server sounds like you. 47 sounds, up to ten recordings each, from the microphone or a file. Players get them when they join, through the same address as the game (module `sounds`). See [docs/SOUNDS.md](https://github.com/botikaolife/cubora/blob/main/docs/SOUNDS.md).
- Launcher: three themes (dark, fully black, light) and a **Developer mode** with a page of technical details, errors, folders and developer documents.
- Launcher: more game rule switches (PvP, mob spawning, fall damage, healing, respawn, phantoms, advancements), quick buttons on the home page and **Make operator** next to who is playing.
- Launcher: the memory slider suggests an amount for your number of players, based on [measurements](https://github.com/botikaolife/cubora/blob/main/docs/PERFORMANCE.md).
- Launcher: a **desktop widget** (off until you switch it on, on the Home page) with the server, players, memory and address, and widget wallpapers for Wallpaper Engine and Lively.
- **The same settings in the launcher, in Minecraft and on Discord.** All three change the same values, so it does not matter where you do it:
  - Launcher: the Features page has a **Your Discord** tab with the channels, roles, welcome, log, AutoMod, tickets and the rest of each Discord server. The page also reads everything again when you open it.
  - Minecraft: `/settings` is sorted into the launcher's categories, and also has the settings of each world and of your Discord. Texts are typed in chat, and only you see them.
  - Discord: the new `/settings` (module `discordsettings`) switches features and changes their settings, for the whole server or one world. It needs the admin server tier. Features that give rights or run commands can only be looked at there.
  - What each place can change is in [docs/SETTINGS.md](https://github.com/botikaolife/cubora/blob/main/docs/SETTINGS.md).
- Launcher: a **Starter kit** page. Add and remove items, choose whether new players get it, or copy exactly what an online player carries. It also has buttons to check the server for problems, write a support report and reload the settings files.
- Rarely used staff commands (`/settings`, `/setup`, `/backup` and others) are no longer suggested while typing. They work as before; `gameplay.short-command-list: false` suggests everything.
- **Troll commands** (module `troll`, off by default): `/troll <player> sound|song|lag|boom|ban|spin|chickens` for operators, with a menu. Nothing is damaged, given or taken, each prank has its own switch, and every use is in the audit log.
- **Set the starter kit in the game:** carry what new players should get and type `/kit set starter`. `/kit add`, `remove`, `show` and `join` work from the console too.
- `/sky` sets day, night or the weather, with a menu, for operators.
- Command suggestions no longer list every command a second time as `cubora:...`.
- A short guide to [shaders](https://github.com/botikaolife/cubora/blob/main/docs/SHADERS.md), which each player installs for themselves.
- Launcher: the Discord page now walks you through the bot step by step, sends a test message and asks whether it arrived, and changes the bot's name, profile picture and banner.
- A linked player's Discord rank shows in Minecraft: its name and colour above the head, in the TAB list and in chat (`ranksync.name-tags`).
- Linked OPs get a real Administrator role on Discord and lose it with their OP (`ranksync.op-admin`, only while `online-mode` is on).
- A drawn welcome picture with the member's avatar and name, in several styles or on your own background (`/welcome action:picture`).
- The Discord log also covers the game (joins, deaths, advancements, commands) and server changes such as roles and timeouts. Log messages are silent.
- `/incall` in Minecraft and a ♪ in the TAB list show who is in a Discord call; `/voice who` on Discord shows calls and who is playing.
- The chat bridge connects several Discord servers, one channel in each, and repeats what is said in one in the others.
- `/bridge` shows how long the last Minecraft message took to reach Discord. Discord messages are relayed before anything else is done with them.
- A brand new, empty Discord server is built by the bot as soon as it joins. Switch it off with `setup.auto-build: false`.
- Seven Discord themes: Cubora Classic, Cozy Cottage, Royal Kingdom, Nether Fortress, Starlight End, Neon Arcade and Clean. A theme is one file, so you can [make your own](https://github.com/botikaolife/cubora/blob/main/docs/DISCORD_THEMES.md).
- `bridge.player-heads` in `config.yml` switches the player heads in Discord chat off.
- **Several worlds on one server**, with the new module `worlds` (off by default): `/worlds create` makes survival, Lifesteal, hardcore, creative, plots and Skyblock worlds, and the lobby is built with the first one.
- Features can be switched per world, so money can be off in Skyblock while profiles work everywhere. Each world has its own rules (PvP, difficulty, always day and more), items, ender chest, XP and bed. See [docs/WORLDS.md](https://github.com/botikaolife/cubora/blob/main/docs/WORLDS.md).
- Launcher: a **Plugins page**. Drag a plugin file onto it or search Modrinth; it warns about a wrong version, a mod or a missing plugin, and switches plugins off or removes them.
- Launcher: the home page shows speed (TPS), memory, processor, the last backup and the Discord bot.
- Launcher: more server settings, in groups (hardcore, flying, spawn protection, idle kick and others).
- Launcher: your own **resource pack** from a download link, optional or required.
- Launcher: an optional switch that updates Minecraft by itself at a start, after a backup. Off unless you switch it on.
- Launcher: **several servers**. With one it opens at once, with more you choose, and they can run at the same time.
- Launcher: **bring in a server you already have**. It copies the worlds, plugins and settings, and recognises the Minecraft version.
- Launcher: the setup asks for **one world or several**. Several worlds come with game modes and a lobby, and minigames if you want.
- Launcher: a **Worlds** page with buttons for time, weather and rules such as "always day", for each world, and which features work there. Worlds can be added, renamed and taken off.
- Launcher: **one address for your friends**. Press Get an address, approve the computer once on playit.gg, and copy the address from the Home page. No router settings, no plugin to install, and it stays the same.
- Launcher: **share your setup** as a code or a file, so that a friend makes the same server: features, worlds, their rules and settings. The bot token, players and buildings are never in it.
- Launcher: **run one server in turns with friends**. When you are away, a friend goes on with the same world. It lives in a folder you share (Google Drive, OneDrive, Dropbox, Syncthing), and only one computer can run it at a time.
- Launcher: **move a whole server** as one file between computers and hosting providers. It also brings in a `.zip` or `.tar.gz` you downloaded from a provider.
- The profile `vanilla` (`/profiles`) switches every extra off.
- Launcher: the **Players** page shows faces, and a "may join" switch for everyone the server knows.
- **Fun worlds**, with the new module `twists`: `/worlds create fun` makes a survival world with a funny twist, chosen by you or drawn by chance. There are 13, such as players ten times smaller or bigger, random drops, full stacks, a floor of lava, one shared health bar and exploding mobs. `/twist` changes it, and any world can have one, also on the launcher's Worlds page. See [docs/TWISTS.md](https://github.com/botikaolife/cubora/blob/main/docs/TWISTS.md).
- **Manhunt**, with the new module `manhunt`: `/worlds create manhunt`, then `/manhunt`. Runners are chosen or drawn, hunters get a compass that points at them, and every round has a new map.

### Fixed
- **The Discord bot was online but did nothing after a restart.** This happened in 1.0.0-beta.1 when the Discord server had a voice channel the bot may not see.
- After a restart the bot knows all members of the Discord server again. Before, a giveaway could end with "Nobody entered", an accepted application gave no role, and a closed ticket asked for no rating, until the person wrote something.
- `/help` on Discord shows the list again when a category has more than 25 commands.
- Launcher: a wrong Minecraft name is pointed out at the field, not only when you press Install.

## [1.0.0-beta.1] - 2026-12-23

The first release. It is a **beta**: try it on a new server or a copy, and keep backups.

### What you get
- **The plugin** for Paper 1.20.1 and newer, with more than 100 features that you switch on and off one by one, and a Discord bot inside it.
- **The launcher** for Windows, macOS and Linux. It sets up a server on your own computer: Java, Paper, the plugin and, if you want, your Discord bot.
- **Ready-made server types:** Friends SMP, Creator SMP, Lifesteal, Survival, Hardcore, Creative, Factions, Skyblock, Prison, Minigames, Events and Roleplay.
- **A hub village** with figures that take players to the game modes, and an endless parkour.
- Homes, shops, auctions, jobs, quests, clans, duels, team games, claims, moderation, backups, permission groups, automations, and connections to Vault, PlaceholderAPI, LuckPerms, WorldEdit, WorldGuard and Geyser.

### Good to know
- **The Discord features have not been tried with a real bot yet.** They have automatic tests only. Please [report](https://github.com/botikaolife/cubora/issues) what does not work.
- The Minecraft side was played with scripted test players on Paper 1.20.1 and 1.21.11, not yet with a full server of people.
- The launcher is not signed with a paid certificate, so Windows and macOS show a warning. The [launcher guide](https://github.com/botikaolife/cubora/blob/main/docs/LAUNCHER.md) says what to do.
- The German, Spanish and French texts were not checked by native speakers.
