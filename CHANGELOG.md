# Changelog

## Unreleased

### Updating from beta 1 or 2
- **With the launcher:** close it and run the new installer over the old one. At the next start your server gets the new plugin and everything moves along. A Discord bot token saved on Linux has to be entered once more.
- **At a hosting provider or on your own Paper server:** delete the plugin's old `.jar` file, then put `cubora.jar` in. [What moves and what to look at](https://github.com/botikaolife/minecord/blob/main/docs/UPGRADING.md#from-100-beta1-or-beta2).
- **If friends take turns** running the server, everyone needs the new launcher.

### The Discord server and bot
- **New look for the server that the bot builds:** channels are called `⨠「💬」general`. Choosing another style shows how `general` looks in each. The styles Cozy Cottage, Royal Kingdom, Nether Fortress, Starlight End and Neon Arcade are gone; a server built with one keeps its names until you build again.
- **The bot asks when it joins a Discord server** whether it should build it. Nothing is made without a yes (`setup.auto-build` is gone).
- **More in every server:** chat, memes, a tutorial, support, tickets with a button for each reason, a building voice room, and the ranks Moderator and VIP.
- **Old channels and ranks can go:** `/setup` lists what is not part of the new server and deletes only what you agree to.
- **The address to join with is always visible** at the top of the channel list and in how-to-join, and everyone gets a message when it changes. The launcher passes its address on by itself.
- **The bot can be run from the launcher's Discord bot page:** build the server with a preview, all its settings, write as the bot, and its name, pictures and what it is playing. In the game: `/settings discord build`.
- **Making a bot takes three steps.** The launcher switches on the two intents itself.
- The bot shows "Playing Cubora Launcher"; change it in the launcher or with `/settings`.
- **The Discord log no longer has every command and join.** Making someone operator, game mode changes and the like are in it. What happens on Discord is also in the console, where the launcher can show only that.
- Fixed: player heads on Discord were often Steve.

### Changed
- Launcher: **Share and move is now Share**, and simpler. It is about the open server, the rarely needed parts are folded away, and a server can be shared while it is on. While a friend runs a shared server, you see the address to join them at, if they have one.
- **New licence: AGPL, version 3 or later** (it was MIT). Who shares Cubora or a changed version of it, or lets others use a changed version over a network, gives the source code and keeps the credit. Selling is allowed, and addons of your own may have any licence. 1.0.0-beta.1 and beta.2 stay under MIT. See [NOTICE.md](https://github.com/botikaolife/minecord/blob/main/NOTICE.md).
- `/cubora about` (for everyone) and the launcher's Licence box show the credit and where the source code is.
- **The setup in the launcher is clearer:** the first step shows the choice between one survival world and a lobby with game modes, only Minecraft versions that Paper has finished are offered, and a wrong number of players or a folder that is already used is told right there.
- **Feature groups have been sorted again,** and switching a group on switches on everything in it.
- **Lifesteal and Hardcore can be on one server,** each in a world of its own. The "Fun" world is called "Challenges" in the launcher.
- **Everything is called Cubora now:** the downloads, the installed app and its folder, `cubora.jar`, `plugins/Cubora`, the `/cubora` command, `cubora.…` permissions, `%cubora_…%` placeholders and the plugin API.
- **A new arrival place in the lobby:** all figures stand in a half circle in front of you, with the endless parkour right there. The games are behind one figure instead of one each. An existing village is built again at the next start; the old one is copied to `plugins/Cubora/old-lobby`.
- Operators in creative mode can build in the lobby without `/hub edit`.
- The starter kit and the daily reward reminder no longer come in the lobby, but in the worlds they belong to. New Skyblock, hardcore, creative, plots and fun worlds start without them.
- In a new Skyblock world everyone starts on the same island. The Worlds page changes that to an island for each.
- Launcher: on Windows the desktop widget stays on your desktop **above live wallpapers** such as Wallpaper Engine and Lively, also after Win+D. The widget wallpapers of beta 2, which replaced your own wallpaper, are gone; the launcher removes them.

### Added
- **Password login** for servers with online mode off: everyone chooses a password at their first join and types it at each later one, in the lobby or in your world. The launcher's Server settings can switch online mode off, say what that means and offer it. Operators, and who forgot theirs, get a code on the Players page. See [LAUNCHER.md](docs/LAUNCHER.md#online-mode-and-password-login).
- Launcher: the home page is a dashboard with players, speed, memory out of the allowed amount, processor and the addresses. The quick buttons are gone from it; time and weather are on the **Worlds** page.
- Launcher: when a server's port is taken, **Start** offers to stop the other server or to use a free port.
- Launcher: three more themes (ocean, nether, end).
- Launcher: the menu is grouped into **Game**, **Friends** and **Server**, which fold open and closed. Updates moved to **Server settings**, the starter kit opens from **Features**.
- Launcher: the home page shows what each world holds and who has the most around them, with an estimated share. Also in the console: `/cubora load`.
- Launcher: the desktop widget also shows whether the server lags, and its memory out of the allowed amount.
- **In the lobby:** a compass for the game modes, double jump and speed. Each has a switch.
- **Start over:** the launcher's Worlds page makes a new map, or the same one untouched. The old map stays on the disk.
- **Your own spawn or lobby** from a `.schem` or `.nbt` file, on the Worlds page or with `/worlds build`.
- **Spawn protection per world:** off, or how many blocks.
- **Plain Minecraft** for a survival world with one button.
- The player list shows who is in which game mode (`worlds.show-mode`).
- **Several twists in one world:** tick as many as you like, in the game (`/twist`) or on the launcher's Worlds page, also while making a "Challenges" world.
- **Two kinds of tiny:** only smaller (walks up a block as usual), or with tiny legs.
- **Our own sounds is a twist now:** recorded sounds can be kept to one world, and each friend can have their own ouch, death cry, munching and level cheer. The launcher's Sounds page is opened from the Worlds page.
- **Hide among the sheep** (`/sheep`): look like a sheep in a flock while a seeker looks for you.
- **A fuller troll menu:** choose sounds and songs, more sounds, and the player's things vanish for 5 seconds and come back.
- Launcher: **let a friend run your server with just their email address.** They sign in with Google, choose the server, and press Start; the newest world travels by itself. It appears once the project is registered at Google.
- **Make your own addon:** a short guide ([docs/ADDONS.md](docs/ADDONS.md)) and a working example to copy (`examples/addon`).
- [Privacy](docs/PRIVACY.md): what the app keeps, and who it talks to.

### Fixed
- Players no longer arrive in lava or water when a world's spawn is there.
- Whoever goes to another world leaves the line for a game, so its message goes away.
- A whitelist request is settled when the player gets in.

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
- **Not tried with a real Discord server or a group of real players yet.** The bot was tested against a stand-in, the game with scripted test players. Please [report](https://github.com/botikaolife/minecord/issues) what does not work.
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
- Launcher: a **Sounds** page. Play the sounds of the game yourself: record your oink and every pig on the server sounds like you. 47 sounds, up to ten recordings each, from the microphone or a file. Players get them when they join, through the same address as the game (module `sounds`). See [docs/SOUNDS.md](https://github.com/botikaolife/minecord/blob/main/docs/SOUNDS.md).
- Launcher: three themes (dark, fully black, light) and a **Developer mode** with a page of technical details, errors, folders and developer documents.
- Launcher: more game rule switches (PvP, mob spawning, fall damage, healing, respawn, phantoms, advancements), quick buttons on the home page and **Make operator** next to who is playing.
- Launcher: the memory slider suggests an amount for your number of players, based on [measurements](https://github.com/botikaolife/minecord/blob/main/docs/PERFORMANCE.md).
- Launcher: a **desktop widget** (off until you switch it on, on the Home page) with the server, players, memory and address, and widget wallpapers for Wallpaper Engine and Lively.
- **The same settings in the launcher, in Minecraft and on Discord.** All three change the same values, so it does not matter where you do it:
  - Launcher: the Features page has a **Your Discord** tab with the channels, roles, welcome, log, AutoMod, tickets and the rest of each Discord server. The page also reads everything again when you open it.
  - Minecraft: `/settings` is sorted into the launcher's categories, and also has the settings of each world and of your Discord. Texts are typed in chat, and only you see them.
  - Discord: the new `/settings` (module `discordsettings`) switches features and changes their settings, for the whole server or one world. It needs the admin server tier. Features that give rights or run commands can only be looked at there.
  - What each place can change is in [docs/SETTINGS.md](https://github.com/botikaolife/minecord/blob/main/docs/SETTINGS.md).
- Launcher: a **Starter kit** page. Add and remove items, choose whether new players get it, or copy exactly what an online player carries. It also has buttons to check the server for problems, write a support report and reload the settings files.
- Rarely used staff commands (`/settings`, `/setup`, `/backup` and others) are no longer suggested while typing. They work as before; `gameplay.short-command-list: false` suggests everything.
- **Troll commands** (module `troll`, off by default): `/troll <player> sound|song|lag|boom|ban|spin|chickens` for operators, with a menu. Nothing is damaged, given or taken, each prank has its own switch, and every use is in the audit log.
- **Set the starter kit in the game:** carry what new players should get and type `/kit set starter`. `/kit add`, `remove`, `show` and `join` work from the console too.
- `/sky` sets day, night or the weather, with a menu, for operators.
- Command suggestions no longer list every command a second time as `cubora:...`.
- A short guide to [shaders](https://github.com/botikaolife/minecord/blob/main/docs/SHADERS.md), which each player installs for themselves.
- Launcher: the Discord page now walks you through the bot step by step, sends a test message and asks whether it arrived, and changes the bot's name, profile picture and banner.
- A linked player's Discord rank shows in Minecraft: its name and colour above the head, in the TAB list and in chat (`ranksync.name-tags`).
- Linked OPs get a real Administrator role on Discord and lose it with their OP (`ranksync.op-admin`, only while `online-mode` is on).
- A drawn welcome picture with the member's avatar and name, in several styles or on your own background (`/welcome action:picture`).
- The Discord log also covers the game (joins, deaths, advancements, commands) and server changes such as roles and timeouts. Log messages are silent.
- `/incall` in Minecraft and a ♪ in the TAB list show who is in a Discord call; `/voice who` on Discord shows calls and who is playing.
- The chat bridge connects several Discord servers, one channel in each, and repeats what is said in one in the others.
- `/bridge` shows how long the last Minecraft message took to reach Discord. Discord messages are relayed before anything else is done with them.
- A brand new, empty Discord server is built by the bot as soon as it joins. Switch it off with `setup.auto-build: false`.
- Seven Discord themes: Cubora Classic, Cozy Cottage, Royal Kingdom, Nether Fortress, Starlight End, Neon Arcade and Clean. A theme is one file, so you can [make your own](https://github.com/botikaolife/minecord/blob/main/docs/DISCORD_THEMES.md).
- `bridge.player-heads` in `config.yml` switches the player heads in Discord chat off.
- **Several worlds on one server**, with the new module `worlds` (off by default): `/worlds create` makes survival, Lifesteal, hardcore, creative, plots and Skyblock worlds, and the lobby is built with the first one.
- Features can be switched per world, so money can be off in Skyblock while profiles work everywhere. Each world has its own rules (PvP, difficulty, always day and more), items, ender chest, XP and bed. See [docs/WORLDS.md](https://github.com/botikaolife/minecord/blob/main/docs/WORLDS.md).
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
- **Fun worlds**, with the new module `twists`: `/worlds create fun` makes a survival world with a funny twist, chosen by you or drawn by chance. There are 13, such as players ten times smaller or bigger, random drops, full stacks, a floor of lava, one shared health bar and exploding mobs. `/twist` changes it, and any world can have one, also on the launcher's Worlds page. See [docs/TWISTS.md](https://github.com/botikaolife/minecord/blob/main/docs/TWISTS.md).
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
- **The Discord features have not been tried with a real bot yet.** They have automatic tests only. Please [report](https://github.com/botikaolife/minecord/issues) what does not work.
- The Minecraft side was played with scripted test players on Paper 1.20.1 and 1.21.11, not yet with a full server of people.
- The launcher is not signed with a paid certificate, so Windows and macOS show a warning. The [launcher guide](https://github.com/botikaolife/minecord/blob/main/docs/LAUNCHER.md) says what to do.
- The German, Spanish and French texts were not checked by native speakers.
