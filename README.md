<div align="center">

<img src="docs/images/banner.jpg" width="100%" alt="Cubora: bring back peak Minecraft. Free and open source, all of it.">

# Cubora - Launch your Minecraft server within minutes

**by Botikaó**

**Everything is open source. Let's revive peak Minecraft.**

Your own Minecraft server on your own computer: one address for your friends, and your phone as the remote. Friends on phones and Windows (Bedrock edition) can join, and so can players without a Microsoft account. Play plain survival, or a world where everyone is ten times smaller.

<a href="https://github.com/botikaolife/cubora/releases/latest/download/Cubora-Launcher-Windows.exe"><img src="docs/images/download-windows.svg" width="420" alt="Download Cubora for Windows"></a>

<a href="https://github.com/botikaolife/cubora/releases/latest/download/Cubora-Phone.apk"><img src="docs/images/download-android.svg" width="420" alt="Download the Cubora server manager for Android"></a>

**Windows:** one click downloads the `.exe`. Windows warns about it: press **More info**, then **Run anyway**.

⚠️ **No "Run anyway" button?** Then it is **Smart App Control** in Windows 11, which blocks Cubora because the file has no paid signature yet.<br>
For now it has to be **off** to run Cubora. That lowers the protection of your whole PC, so [read this first](docs/LAUNCHER.md#if-smart-app-control-blocks-it).<br>
There is no signed version yet.

**Android:** open the downloaded file and allow your browser to install apps when Android asks. The app controls a server that runs on your computer.

**You need:** Windows 10 or newer (64-bit), macOS or Linux, 8 GB of memory and about 2 GB of free disk. Friends need Minecraft (Java or Bedrock). The Android app needs Android 8 or newer.

[Mac, Linux and other downloads](#download)

[![Release](https://img.shields.io/github/v/release/botikaolife/cubora?include_prereleases&label=release&color=6cc24a)](https://github.com/botikaolife/cubora/releases/latest)
[![Paper 1.20.1+](https://img.shields.io/badge/Paper-1.20.1%20and%20newer-6cc24a)](docs/COMPATIBILITY.md)
[![Licence: AGPL-3.0](https://img.shields.io/badge/licence-AGPL--3.0-6cc24a)](NOTICE.md)

[Features](#what-is-in-it) · [Guide](docs/LAUNCHER.md) · [Translate](#help-translate-it-takes-one-file) · [Report a problem](https://github.com/botikaolife/cubora/issues) · [Help build it](#help-build-it)

<sub>Social</sub><br>
<a href="https://discord.gg/YEbB3juR5r"><img src="docs/images/discord.svg" width="190" alt="Cubora on Discord"></a>
<a href="https://www.youtube.com/@getcubora"><img src="docs/images/youtube.svg" width="190" alt="Cubora on YouTube"></a>
<a href="https://www.tiktok.com/@getcubora"><img src="docs/images/tiktok.svg" width="190" alt="Cubora on TikTok"></a>
<a href="https://www.instagram.com/getcubora/"><img src="docs/images/instagram.svg" width="190" alt="Cubora on Instagram"></a>

</div>

![The hub village that Cubora builds: houses with market stalls around a big oak](docs/images/hub-village.jpg)

One download sets up everything and starts the server. It begins as normal Minecraft, and then you switch on what you like.

## Your phone is the remote

![Phone control: the server's status and actions, the players, the world's time, weather and rules, and performance graphs](docs/images/phone.png)

Your server stays on your computer. The phone only controls it, like a remote.

1. **On the computer,** open **Phone control** in the launcher and switch it on. To use it away from home, switch on **From anywhere** too.
2. **Press Pair a phone** and scan the code with the camera of your phone.
3. **Tap Connect.** It works in the browser (add it to the home screen), and on Android also [as an app](https://github.com/botikaolife/cubora/releases/latest/download/Cubora-Phone.apk), which needs From anywhere.

What you can do from there:

- **Start, stop, restart and back up** with one tap, and see who is on.
- **Players, worlds, weather, rules** and nearly every setting of the launcher.
- **Performance** over the last two hours: speed, processor, memory, players.
- **Your own actions:** one button that does up to ten things in a row.
- **Invite a friend** who can fix the server when you can't, with only the rights you give.
- **iPhone and Android.** Everything is encrypted between the phone and your computer ([how it works](docs/LAUNCHER.md#phone-control)).

The computer has to be on, with the launcher open.

## Why Cubora

- **No command line, no config files.** The launcher gets Java, Paper and the plugin, and runs the server.
- **One address for your friends,** without touching your router.
- **Bedrock players** on phones and Windows can join too.
- **Players without a Microsoft account** can join if you switch online mode off. Then anyone can use any name, so Cubora offers password login ([what to know](docs/LAUNCHER.md#online-mode-and-password-login)).
- **Chaos Modes and Manhunt,** like in the viral shorts: tiny players, random drops, rising lava, one health bar for everyone.
- **Several game modes on one server:** Survival, Lifesteal, Skyblock, One Block, creative plots and minigames, each in its own world, with a lobby.
- **A Discord bot that lives inside the server.** One shared chat, and it builds your Discord server for you.
- **Take turns.** Friends can run the same world on their own computers, one after another.
- **More than 100 features, each with a switch.** Turning one off keeps its data.
- **Free and open source.** No premium version, no statistics.

## Download

**On your own computer:** the launcher sets up everything.

| Windows | Mac | Linux |
|---|---|---|
| [**Download for Windows**](https://github.com/botikaolife/cubora/releases/latest/download/Cubora-Launcher-Windows.exe) | [**Apple chip (M1 or newer)**](https://github.com/botikaolife/cubora/releases/download/v1.0.0-beta.6/Cubora-Launcher-macOS-arm64.dmg) · [**Intel**](https://github.com/botikaolife/cubora/releases/download/v1.0.0-beta.6/Cubora-Launcher-macOS-x64.dmg) | [**Ubuntu, Debian, Mint**](https://github.com/botikaolife/cubora/releases/latest/download/Cubora-Launcher-Linux.deb) · [**Other**](https://github.com/botikaolife/cubora/releases/latest/download/Cubora-Launcher-Linux.AppImage) |

**At a hosting provider, or on a Paper server you already have:** you only need the plugin, [**download it here**](https://github.com/botikaolife/cubora/releases/latest/download/cubora.jar).

**On your phone:** scanning the code in the launcher needs no download. Android users can also [**download the app**](https://github.com/botikaolife/cubora/releases/latest/download/Cubora-Phone.apk).

> **This is a beta.** The Minecraft side was played with scripted test players, not with a big group of real ones. Of the Discord features only building the Discord server was tried on a real one. Phone control was tried over the internet with an Android emulator, not yet on many real phones. Try it on a new server first, keep backups, and [tell us](https://github.com/botikaolife/cubora/issues) what breaks.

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

### Chaos Modes, like in the viral shorts

| | |
|---|---|
| **Your size** | 10 times smaller, tiny with tiny legs, 10 times bigger |
| **Your blocks** | Every block drops a random item, or a whole stack |
| **The ground** | The floor is lava, the lava rises, or only one kind of block is safe to stand on |
| **Your friends** | One health bar for everyone, or Death swap, where all change places every five minutes |
| **Surprises** | A random potion effect every minute, only one letter allowed, say it and it's gone, grow as you mine |
| **Manhunt** | One runs to beat the dragon, the others hunt with a compass |

Mix several in one world, or let chance draw a new one every 20 minutes ([guide](docs/TWISTS.md)).

### Fun with friends

- **Pranks:** fake lag, a fake ban, chicken rain, explosions that aren't, scary sounds, songs only they hear, a spinning view, things that vanish and come back
- **Your own sounds:** record your oink, ouch or munching, and the game plays it ([guide](docs/SOUNDS.md))
- **Hide among the sheep:** look like one of the flock while a seeker looks for you
- **Minigames:** duels, free-for-all, sumo, spleef, TNT run, parkour, hide-and-seek, team fights, team deathmatch, capture the flag
- **Events:** tournaments, treasure hunts and world bosses

### Game modes and worlds

- **Several worlds on one server,** each with its own rules, features and items ([guide](docs/WORLDS.md))
- **Game modes:** Survival, Lifesteal, Hardcore, Skyblock, One Block, Creative, building plots, Prison mines, Factions, Roleplay
- **A lobby:** a ready-built village with figures that take you to each game mode, and an endless parkour. Or bring your own build
- **Ready-made server types** that switch on what fits together, or your own mix

### Discord and Minecraft, connected

- **One shared chat** between the game and a Discord channel
- **Linked accounts, shared ranks and shared bans:** what you are on one side, you are on the other
- **Your Discord server built for you,** with a preview, in six themes
- **Tickets, giveaways, role menus, levels, suggestions, applications, own voice rooms, welcome pictures, moderation and logs**
- **Run the server from Discord:** who is on, settings, kicks, warnings about lag and backups

### Everyday play

- **Getting around:** homes, warps, teleport to friends, random teleport, spawn
- **Together:** friends, parties, teams, private messages, mail
- **Ranks** such as VIP or Helper, with colours in chat and rights of their own
- **Money:** shops, chest shops, auctions, trading, jobs, a bank, bounties
- **Goals:** daily quests and rewards, achievements, seasons, crates, statistics
- **Items:** starter kits, a double ender chest and workstation commands

### The launcher

- **A server in a few clicks:** it gets Java, Paper and the plugin, or takes over a server you have
- **One address for your friends** through playit.gg, without touching your router
- **Everything with buttons:** players, worlds, features, time, weather, memory, updates, backups
- **Phone control** from anywhere, with invitations for friends
- **Several servers,** and friends who take turns running the same one
- **A desktop widget** that shows who is on, and themes to choose from
- **Updates itself,** and downloads only what changed
- **Ready to translate** into any language ([it takes one file](docs/TRANSLATING.md))

### Safe and in your hands

- **Protection:** land claims, block history with undo, spawn protection, chat filter, whitelist, password login for servers with online mode off
- **For your helpers:** reports, warnings, mutes, appeals, maintenance mode, an activity log
- **Backups, health and security checks**
- **Your own commands, menus and automations** without programming, and [addons](docs/ADDONS.md) with it

![The hub village from above, in a valley with forest, fields and a river](docs/images/hub-from-above.jpg)

- **Works with** Vault, PlaceholderAPI, LuckPerms, WorldEdit, WorldGuard and Geyser. None is required. See [`docs/INTEGRATIONS.md`](docs/INTEGRATIONS.md).
- **Coming from EssentialsX?** `/datamove` takes over homes, warps and money.
- **Your data stays with you,** in a file on your server. [`SECURITY.md`](SECURITY.md) lists everything that leaves it.

## Help translate, it takes one file

Download [one file with every English text](translations/en/all.yml), let Claude or another AI translate it into your language, check it and upload it in your browser. [The easy guide](docs/TRANSLATING.md) has the prompt to copy. No programming.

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
