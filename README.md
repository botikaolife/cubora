<div align="center">

<img src="docs/images/banner.jpg" width="100%" alt="Cubora: bring back peak Minecraft. Free and open source, all of it.">

# Cubora - Launch your Minecraft server within minutes

**Everything is open source. Let's revive peak Minecraft.**

Start your own server on your own computer, send your friends one address, and turn it into anything from plain survival to a world where everyone is ten times smaller.

<a href="https://github.com/botikaolife/cubora/releases/latest/download/Cubora-Launcher-Windows.exe"><img src="docs/images/download-windows.svg" width="420" alt="Download Cubora for Windows"></a>

One click downloads the `.exe`. Windows warns about it: press **More info**, then **Run anyway**.

⚠️ **No "Run anyway" button?** Then it is **Smart App Control** in Windows 11, which blocks Cubora because the file has no paid signature yet.<br>
For now it has to be **off** to run Cubora. That lowers the protection of your whole PC, so [read this first](docs/LAUNCHER.md#if-smart-app-control-blocks-it).<br>
There is no signed version yet.

[Linux and other downloads](#download)

[![Release](https://img.shields.io/github/v/release/botikaolife/cubora?include_prereleases&label=release&color=6cc24a)](https://github.com/botikaolife/cubora/releases/latest)
[![Paper 1.20.1+](https://img.shields.io/badge/Paper-1.20.1%20and%20newer-6cc24a)](docs/COMPATIBILITY.md)
[![Licence: AGPL-3.0](https://img.shields.io/badge/licence-AGPL--3.0-6cc24a)](NOTICE.md)

[Features](#what-is-in-it) · [Guide](docs/LAUNCHER.md) · [Report a problem](https://github.com/botikaolife/cubora/issues) · [Help build it](#help-build-it)

Follow Cubora: [Discord](https://discord.gg/YEbB3juR5r) · [YouTube](https://www.youtube.com/@getcubora) · [TikTok](https://www.tiktok.com/@getcubora) · [Instagram](https://www.instagram.com/getcubora/)

</div>

![The hub village that Cubora builds: houses with market stalls around a big oak](docs/images/hub-village.jpg)

One download sets up everything and starts the server. It begins as normal Minecraft, and then you switch on the fun:

- **Fun worlds.** Tiny or giant players, random drops, a floor of lava: 15 twists to pick from, or let chance decide.
- **Manhunt.** Hunters against runners, with a compass that points the way.
- **Your own sounds.** Record an oink, and every pig on the server sounds like you.
- **A lobby with game modes.** Skyblock, Lifesteal, creative plots and team minigames on one server, each in its own world.
- **Troll your friends.** Fake lag, a fake ban, chickens out of nowhere. Nothing gets broken.
- **A Discord bot that lives inside the server.** One shared chat, and it builds your Discord server for you, in six themes.
- **Your server on your desktop.** A widget that sits above your wallpaper, also a live one.
- **Take turns.** Friends can run the same world on their own computers, one after another.

And the everyday things work without a command line:

- **Runs on your own computer.** The launcher gets Java, Paper and the plugin, and starts the server. No command line and no config files.
- **Manage it with buttons.** Who may join, operators, time of day, weather and a few game rules.
- **More than 100 features, each with a switch.** Turn on homes, shops, clans or minigames, and leave off what you don't want. Turning one off keeps its data.
- **Free and open source.** No account, no premium version, no statistics.

## Download

**On your own computer:** the launcher sets up everything.

| Windows | Mac | Linux |
|---|---|---|
| [**Download for Windows**](https://github.com/botikaolife/cubora/releases/latest/download/Cubora-Launcher-Windows.exe) | Coming soon | [**Ubuntu, Debian, Mint**](https://github.com/botikaolife/cubora/releases/latest/download/Cubora-Launcher-Linux.deb) · [**Other**](https://github.com/botikaolife/cubora/releases/latest/download/Cubora-Launcher-Linux.AppImage) |

**At a hosting provider, or on a Paper server you already have:** you only need the plugin, [**download it here**](https://github.com/botikaolife/cubora/releases/latest/download/cubora.jar).

> **This is a beta.** The Discord features have automatic tests but have not been tried with a real bot yet, and the Minecraft side was played with scripted test players. Try it on a new server first, keep backups, and [tell us](https://github.com/botikaolife/cubora/issues) what breaks.

You need Windows 10 or newer (64-bit) or Linux, 8 GB of memory, about 2 GB of free disk, and Minecraft: Java Edition for everyone who joins.

## Start in five minutes

### With the launcher

1. Install it and choose **Make a new server**, or bring in one you already have. Windows and macOS warn about it, because it is not signed with a paid certificate. [What to do then](docs/LAUNCHER.md#install-it).
2. Choose one plain world, or several with game modes such as Skyblock or Lifesteal and a lobby. It starts as normal Minecraft, and you switch on what you like.
3. Connect a Discord bot, or skip it.
4. Press **Install**, then **Start**. Join with the address `localhost`.

The page **How friends join** in the launcher shows how others reach your server. The server and the bot are on while the launcher is open.

| Your server at a glance | Every feature has a switch |
|---|---|
| ![The launcher's home page: the server is on, with buttons to restart and stop it](docs/images/launcher-home.png) | ![The launcher's features page: a list of features, each with a switch](docs/images/launcher-features.png) |

### With the plugin

1. Put the plugin file into the `plugins` folder of your Paper server and restart it.
2. In the game, type `/setup`, or pick a ready-made server type with `/profiles`.
3. Type `/cubora check`. It says what still needs fixing.

[`INSTALL.md`](INSTALL.md) has the details and shows how to create the Discord bot. Never share its token.

## What is in it

Everything below is in the download, free, and has its own switch. [The full list](docs/FEATURE_CATALOG.md) says what each feature does and which command it has.

### 🎬 Chaos Modes, like in the viral shorts

| | |
|---|---|
| **Your size** | 10 times smaller, tiny with tiny legs, 10 times bigger, creatures of all sizes |
| **Your blocks** | Every block drops a random item, or a whole stack, or has a creature inside |
| **The ground** | The floor is lava, or only one kind of block is safe to stand on |
| **Your friends** | One health bar for everyone, or all swap places every five minutes |
| **Surprises** | Growing gravity, a random potion effect every minute, creatures that explode |
| **Manhunt** | One runs to beat the dragon, the others hunt with a compass |

Mix several in one world, or let chance draw a new one every 20 minutes ([guide](docs/TWISTS.md)).

### 😂 Fun with friends

- **Pranks:** fake lag, a fake ban, chicken rain, explosions that aren't, scary sounds, songs only they hear, a spinning view, things that vanish and come back
- **Your own sounds:** record your oink, ouch or munching, and the game plays it ([guide](docs/SOUNDS.md))
- **Hide among the sheep:** look like one of the flock while a seeker looks for you
- **Minigames:** duels, free-for-all, sumo, spleef, TNT run, parkour, hide-and-seek, team fights, team deathmatch, capture the flag
- **Events:** tournaments, treasure hunts and world bosses

### 🌍 Game modes and worlds

- **Several worlds on one server,** each with its own rules, features and items ([guide](docs/WORLDS.md))
- **Game modes:** Survival, Lifesteal, Hardcore, Skyblock, Creative, building plots, Prison mines, Factions, Roleplay
- **A lobby:** a ready-built village with figures that take you to each game mode, and an endless parkour. Or bring your own build
- **Ready-made server types** that switch on what fits together, or your own mix

### 💬 Discord and Minecraft, connected

- **One shared chat** between the game and a Discord channel
- **Linked accounts, shared ranks and shared bans:** what you are on one side, you are on the other
- **Your Discord server built for you,** with a preview, in six themes
- **Tickets, giveaways, role menus, levels, suggestions, applications, own voice rooms, welcome pictures, moderation and logs**
- **Run the server from Discord:** who is on, settings, kicks, warnings about lag and backups

### ⛏️ Everyday play

- **Getting around:** homes, warps, teleport to friends, random teleport, spawn
- **Together:** friends, parties, clans, private messages, mail
- **Ranks** such as VIP or Helper, with colours in chat and rights of their own
- **Money:** shops, chest shops, auctions, trading, jobs, a bank, bounties
- **Goals:** daily quests and rewards, achievements, seasons, crates, statistics
- **Items:** starter kits, a double ender chest and workstation commands

### 🚀 The launcher

- **A server in a few clicks:** it gets Java, Paper and the plugin, or takes over a server you have
- **One address for your friends** through playit.gg, without touching your router
- **Everything with buttons:** players, worlds, features, time, weather, memory, updates, backups
- **Several servers,** and friends who take turns running the same one
- **A desktop widget** that shows who is on, and themes to choose from

### 🛡️ Safe and in your hands

- **Protection:** land claims, block history with undo, spawn protection, chat filter, whitelist, password login for servers with online mode off
- **For your helpers:** reports, warnings, mutes, appeals, maintenance mode, an activity log
- **Backups, health and security checks**
- **Your own commands, menus and automations** without programming, and [addons](docs/ADDONS.md) with it

![The hub village from above, in a valley with forest, fields and a river](docs/images/hub-from-above.jpg)

- **Works with** Vault, PlaceholderAPI, LuckPerms, WorldEdit, WorldGuard and Geyser. None is required. See [`docs/INTEGRATIONS.md`](docs/INTEGRATIONS.md).
- **Coming from EssentialsX?** `/datamove` takes over homes, warps and money.
- **Your data stays with you,** in a file on your server. [`SECURITY.md`](SECURITY.md) lists everything that leaves it.

## Help build it

You don't have to know Java. Translating, testing a Minecraft version and improving a guide all help.

- [Your first contribution](docs/FIRST_CONTRIBUTION.md), step by step
- [Make your own addon](docs/ADDONS.md), a small plugin that builds on Cubora
- [First tasks](docs/FIRST_TASKS.md) that are ready to pick
- [Share an idea](docs/IDEAS.md)
- [Rules for code](CONTRIBUTING.md)

To build the plugin yourself you need JDK 17 or newer and Maven:

```bash
git clone https://github.com/botikaolife/cubora.git
cd cubora/plugin
mvn -B -q verify     # makes target/cubora.jar
```

The plugin's code is in [`plugin/`](plugin/), the launcher's in [`launcher/`](launcher/).

## More

[Help](SUPPORT.md) · [Troubleshooting](docs/TROUBLESHOOTING.md) · [All documents](docs/README.md) · [Changelog](CHANGELOG.md) · [Security](SECURITY.md) · [AGPL licence and credit](NOTICE.md)

If you like Cubora, a star helps others find it.

NOT AN OFFICIAL MINECRAFT PRODUCT. NOT APPROVED BY OR ASSOCIATED WITH MOJANG OR MICROSOFT.
