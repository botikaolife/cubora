<div align="center">

<img src="launcher/build/icon.png" width="96" alt="">

# MineCord Server Builder

**Your own Minecraft server, with its own Discord bot, in a few clicks.**

[![Release](https://img.shields.io/github/v/release/botikaolife/minecord?include_prereleases&label=release&color=6cc24a)](https://github.com/botikaolife/minecord/releases/latest)
[![Paper 1.20.1+](https://img.shields.io/badge/Paper-1.20.1%20and%20newer-6cc24a)](docs/COMPATIBILITY.md)
[![Licence: MIT](https://img.shields.io/badge/licence-MIT-6cc24a)](LICENSE)

[**Download**](#download) · [Features](#what-is-in-it) · [Guide](docs/LAUNCHER.md) · [Report a problem](https://github.com/botikaolife/minecord/issues) · [Help build it](#help-build-it)

</div>

![The hub village that MineCord builds: houses with market stalls around a big oak](docs/images/hub-village.jpg)

Running a Minecraft server usually means a dozen plugins, a dozen config files and a Discord bot hosted somewhere else. MineCord is one download instead.

- **Runs on your own computer.** The launcher gets Java, Paper and the plugin, asks what kind of server you want, and starts it. No command line and no config files.
- **The Discord bot lives inside the server.** Chat bridge, account linking, tickets, giveaways and moderation, without hosting a bot anywhere.
- **More than 100 features, each with a switch.** Turn on homes, shops, clans or minigames, and leave off what you don't want. Turning one off keeps its data.
- **Free and open source.** No account, no premium version, no statistics.

## Download

**On your own computer:** the launcher sets up everything.

| Windows | Mac | Linux |
|---|---|---|
| [**Download for Windows**](https://github.com/botikaolife/minecord/releases/latest/download/MineCord-Launcher-Windows.exe) | [**Apple chip**](https://github.com/botikaolife/minecord/releases/latest/download/MineCord-Launcher-macOS-arm64.dmg) · [**Intel**](https://github.com/botikaolife/minecord/releases/latest/download/MineCord-Launcher-macOS-x64.dmg) | [**Ubuntu, Debian, Mint**](https://github.com/botikaolife/minecord/releases/latest/download/MineCord-Launcher-Linux.deb) · [**Other**](https://github.com/botikaolife/minecord/releases/latest/download/MineCord-Launcher-Linux.AppImage) |

**At a hosting provider, or on a Paper server you already have:** you only need the plugin, [**minecord.jar**](https://github.com/botikaolife/minecord/releases/latest/download/minecord.jar).

> **This is a beta.** The Discord features have automatic tests but have not been tried with a real bot yet, and the Minecraft side was played with scripted test players. Try it on a new server first, keep backups, and [tell us](https://github.com/botikaolife/minecord/issues) what breaks.

## Start in five minutes

### With the launcher

1. Install it and choose **On this computer**. Windows and macOS warn about it, because it is not signed with a paid certificate. [What to do then](docs/LAUNCHER.md#install-it).
2. Pick a server style, such as Friends, Survival or Lifesteal.
3. Connect a Discord bot, or skip it.
4. Press **Install**, then **Start**. Join with the address `localhost`.

The page **How friends join** in the launcher shows how others reach your server. The server and the bot are on while the launcher is open.

| Your server at a glance | Every feature has a switch |
|---|---|
| ![The launcher's home page: the server is on, with buttons to restart and stop it](docs/images/launcher-home.png) | ![The launcher's features page: a list of features, each with a switch](docs/images/launcher-features.png) |

### With the plugin

1. Put `minecord.jar` into the `plugins` folder of your Paper server and restart it.
2. In the game, type `/setup`, or pick a ready-made server type with `/profiles`.
3. Type `/minecord check`. It says what still needs fixing.

[`INSTALL.md`](INSTALL.md) has the details and shows how to create the Discord bot. Never share its token.

## What is in it

| | |
|---|---|
| **Everyday play** | Homes, warps, teleport requests, kits, mail, private messages, land claims |
| **Money and goals** | Shops, chest shops, auctions, trading, jobs, daily quests, crates, seasons |
| **Playing together** | Friends, parties, clans, duels, capture the flag, spleef, treasure hunts, world bosses |
| **Hub** | A ready-built village, figures that take players to the game modes, an endless parkour |
| **Server types** | Friends SMP, Creator SMP, Lifesteal, Survival, Hardcore, Creative, Factions, Skyblock, Prison, Minigames, Events, Roleplay, or your own mix |
| **Running a server** | Bans and reports, block history with rollback, permission groups, backups, health checks, automations without code |
| **Discord** | Chat bridge, account linking, moderation, tickets, giveaways, role menus, logs, voice rooms |

![The hub village from above, in a valley with forest, fields and a river](docs/images/hub-from-above.jpg)

- **Works with** Vault, PlaceholderAPI, LuckPerms, WorldEdit, WorldGuard and Geyser. None is required. See [`docs/INTEGRATIONS.md`](docs/INTEGRATIONS.md).
- **Coming from EssentialsX?** `/datamove` takes over homes, warps and money.
- **Your data stays with you,** in a file on your server. [`SECURITY.md`](SECURITY.md) lists everything that leaves it.

## Help build it

You don't have to know Java. Translating, testing a Minecraft version and improving a guide all help.

- [Your first contribution](docs/FIRST_CONTRIBUTION.md), step by step
- [First tasks](docs/FIRST_TASKS.md) that are ready to pick
- [Rules for code](CONTRIBUTING.md)

To build the plugin yourself you need JDK 17 or newer and Maven:

```bash
git clone https://github.com/botikaolife/minecord.git
cd minecord/plugin
mvn -B -q verify     # makes target/minecord.jar
```

The plugin's code is in [`plugin/`](plugin/), the launcher's in [`launcher/`](launcher/). [`backend/`](backend/) and [`supabase/`](supabase/) are a paused experiment that you don't need.

## More

[Help](SUPPORT.md) · [Troubleshooting](docs/TROUBLESHOOTING.md) · [All documents](docs/README.md) · [Changelog](CHANGELOG.md) · [Roadmap](docs/ROADMAP.md) · [Security](SECURITY.md) · [MIT licence](LICENSE)

If you like MineCord, a star helps others find it.

NOT AN OFFICIAL MINECRAFT PRODUCT. NOT APPROVED BY OR ASSOCIATED WITH MOJANG OR MICROSOFT.
