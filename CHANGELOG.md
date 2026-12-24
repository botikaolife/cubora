# Changelog

## Unreleased

**MineCord is now Cubora.** Your server, world and settings stay where they are. Internal names also stay: the folder `plugins/Minecord`, the file `minecord.jar`, the `/minecord` command, permissions and placeholders.

### Changed
- The Discord bot is now invited with **Administrator**. Whoever has its token can do anything on that Discord server, so keep it secret.
- On Discord, `/link` is the one command for your account: `/account` and `/unlink` are now options of it. `/linkedrole` is hidden from members without Manage Server.
- The Discord library is updated to JDA 6.7.0, which handles the channels Discord has hidden from bots since 16 November 2026.
- The launcher no longer points to one hosting provider; it lists several.
- Discord `/setup` is new. It asks who the server is for, how many people there are and what you use, shows what it will build, and never deletes anything. Run it again whenever you want to change something. Everyone can see the screen, only an Administrator can press the buttons.
- General chat and Minecraft chat are now **one channel**. The bot finds yours, also when it is only called "chat", and you can pick another. Minecraft messages show the player's head and name; joins and deaths are small grey lines; a picture sent on Discord is a short `[picture]` in the game that opens on click.
- The five old Discord layouts are gone, and so is a layout saved with the old Customize screen. Channels that were already built stay.

### Added
- A linked player's Discord rank shows in Minecraft: its name and colour above the head, in the TAB list and in chat (`ranksync.name-tags`).
- Linked OPs get a real Administrator role on Discord and lose it with their OP (`ranksync.op-admin`, only while `online-mode` is on).
- A drawn welcome picture with the member's avatar and name, in several styles or on your own background (`/welcome action:picture`).
- The Discord log also covers the game (joins, deaths, advancements, commands) and server changes such as roles and timeouts. Log messages are silent.
- `/incall` in Minecraft and a ♪ in the TAB list show who is in a Discord call; `/voice who` on Discord shows calls and who is playing.
- The chat bridge connects several Discord servers, one channel in each, and repeats what is said in one in the others.
- `/bridge` shows how long the last Minecraft message took to reach Discord. Discord messages are relayed before anything else is done with them.
- A brand new, empty Discord server is built by the bot as soon as it joins. Switch it off with `setup.auto-build: false`.
- Seven Discord themes: Cubora Classic, Cozy Cottage, Royal Kingdom, Nether Fortress, Starlight End, Neon Arcade and Clean. A theme is one file, so you can [make your own](docs/DISCORD_THEMES.md).
- `bridge.player-heads` in `config.yml` switches the player heads in Discord chat off.
- **Several worlds on one server**, with the new module `worlds` (off by default): `/worlds create` makes survival, Lifesteal, hardcore, creative, plots and Skyblock worlds, and the lobby is built with the first one.
- Features can be switched per world, so money can be off in Skyblock while profiles work everywhere. Each world has its own rules (PvP, difficulty, always day and more), items, ender chest, XP and bed. See [docs/WORLDS.md](docs/WORLDS.md).
- Launcher: a **World** page with buttons for time, weather, difficulty and game rules such as "always day".
- Launcher: the **Players** page shows faces, and a "may join" switch for everyone the server knows.

- **Fun worlds**, with the new module `twists`: `/worlds create fun` makes a survival world with a funny twist, chosen by you or drawn by chance. There are 13, such as players ten times smaller or bigger, random drops, full stacks, a floor of lava, one shared health bar and exploding mobs. `/twist` changes it, and any world can have one. See [docs/TWISTS.md](docs/TWISTS.md).
- **Manhunt**, with the new module `manhunt`: `/worlds create manhunt`, then `/manhunt`. Runners are chosen or drawn, hunters get a compass that points at them, and every round has a new map.

### Fixed
- Launcher: a wrong Minecraft name is pointed out at the field, not only when you press Install.

## [1.0.0-beta.1] - 2026-12-23

The first release. It is a **beta**: try it on a new server or a copy, and keep backups.

### What you get
- **The plugin** `minecord.jar` for Paper 1.20.1 and newer, with more than 100 features that you switch on and off one by one, and a Discord bot inside it.
- **The launcher** for Windows, macOS and Linux. It sets up a server on your own computer: Java, Paper, the plugin and, if you want, your Discord bot.
- **Ready-made server types:** Friends SMP, Creator SMP, Lifesteal, Survival, Hardcore, Creative, Factions, Skyblock, Prison, Minigames, Events and Roleplay.
- **A hub village** with figures that take players to the game modes, and an endless parkour.
- Homes, shops, auctions, jobs, quests, clans, duels, team games, claims, moderation, backups, permission groups, automations, and connections to Vault, PlaceholderAPI, LuckPerms, WorldEdit, WorldGuard and Geyser.

### Which file do I need?
| You have | Download |
|---|---|
| Windows | `MineCord-Launcher-Windows.exe` |
| A Mac with an Apple chip | `MineCord-Launcher-macOS-arm64.dmg` |
| A Mac with Intel | `MineCord-Launcher-macOS-x64.dmg` |
| Ubuntu, Debian or Mint | `MineCord-Launcher-Linux.deb` |
| Other Linux | `MineCord-Launcher-Linux.AppImage` |
| A server at a hosting provider, or your own Paper server | `minecord.jar` |

### Good to know
- **The Discord features have not been tried with a real bot yet.** They have automatic tests only. Please [report](https://github.com/botikaolife/minecord/issues) what does not work.
- The Minecraft side was played with scripted test players on Paper 1.20.1 and 1.21.11, not yet with a full server of people.
- The launcher is not signed with a paid certificate, so Windows and macOS show a warning. The [launcher guide](https://github.com/botikaolife/minecord/blob/main/docs/LAUNCHER.md) says what to do.
- The German, Spanish and French texts were not checked by native speakers.

How it was built, step by step: [development history](https://github.com/botikaolife/minecord/blob/main/docs/HISTORY.md).
