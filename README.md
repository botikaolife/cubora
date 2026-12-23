# MineCord

**One plugin for your Minecraft server, with a Discord bot inside it.** Homes, shops, clans, minigames, moderation, tickets and much more. Switch on what you want and leave the rest off.

Free and open source, for Paper 1.20.1 and newer.

> **Not released yet.** The download links below start working with the first release. Until then you can build the plugin or the launcher yourself. The Minecraft side was tried with scripted test players. The Discord side has not been tried with a real bot yet.

## Choose your download

| | On your own computer | At a hosting provider, or on a Paper server you already have |
|---|---|---|
| **What you need** | The **launcher**, an app that sets up everything | Only the **plugin**, one file |
| **Download** | [Windows](https://github.com/botikaolife/minecord/releases/latest/download/MineCord-Launcher-Windows.exe)<br>Mac with [Apple chip](https://github.com/botikaolife/minecord/releases/latest/download/MineCord-Launcher-macOS-arm64.dmg) or [Intel](https://github.com/botikaolife/minecord/releases/latest/download/MineCord-Launcher-macOS-x64.dmg)<br>[Ubuntu, Debian, Mint](https://github.com/botikaolife/minecord/releases/latest/download/MineCord-Launcher-Linux.deb)<br>[Other Linux](https://github.com/botikaolife/minecord/releases/latest/download/MineCord-Launcher-Linux.AppImage) | [minecord.jar](https://github.com/botikaolife/minecord/releases/latest/download/minecord.jar) |
| **Good for** | Playing with friends without knowing how servers work | A server that stays on all day |
| **The server is on** | While the launcher is open | As long as your provider runs it |
| **Guide** | [Launcher guide](docs/LAUNCHER.md) | [Install the plugin](#install-the-plugin) |

Both use the same plugin. The Discord bot runs inside the Minecraft server, so it is online only while the server is.

![The launcher's home page: the server is on, with buttons to restart and stop it](docs/images/launcher-home.png)

The launcher is in English. So far it has only been run on Linux, not on Windows or macOS. It is not signed with a paid certificate, so Windows and macOS show a warning when you open it. The [guide](docs/LAUNCHER.md) says what to do.

## Install the plugin

You need a Paper server. Until the first release you also build the file yourself, with JDK 17 or newer and Maven. [`docs/COMPATIBILITY.md`](docs/COMPATIBILITY.md) says which Java your Minecraft version needs.

1. Build it. This runs the tests and makes `plugin/target/minecord.jar`:
   ```bash
   git clone https://github.com/botikaolife/minecord.git
   cd minecord/plugin
   mvn -B -q verify
   ```
2. Stop the server, put `minecord.jar` into its `plugins` folder and start it again. At a hosting provider, upload the file with their file manager.
3. In the game, type `/setup` and pick what your server should have. `/profiles` has ready-made server types.
4. Type `/minecord check`. It says what still needs fixing.

The Discord bot is optional. [`INSTALL.md`](INSTALL.md) shows how to create one. Never share its token.

## What it can do

| | |
|---|---|
| **Everyday play** | Homes, warps, teleport requests, kits, mail, private messages, claims |
| **Money and goals** | Shops, chest shops, auctions, trading, jobs, daily quests, crates, seasons |
| **Playing together** | Friends, parties, clans, duels, capture the flag, spleef, treasure hunts, world bosses |
| **Server types** | Friends SMP, Creator SMP, Lifesteal, Survival, Hardcore, Creative, Factions, Skyblock, Prison, Minigames, Events, Roleplay, or your own mix |
| **Running a server** | Bans and reports, block history with rollback, permission groups, backups, health checks, automations without code |
| **Discord** (not tried with a real bot yet) | Chat bridge, account linking, moderation, tickets, giveaways, role menus, logs, voice rooms |

- **Everything has a switch.** `/settings` turns features on and off. Switching one off keeps its data.
- **It works with other plugins:** Vault, PlaceholderAPI, LuckPerms, WorldEdit, WorldGuard and Geyser. See [`docs/INTEGRATIONS.md`](docs/INTEGRATIONS.md).
- **You can move over.** `/datamove` takes homes, warps and money from EssentialsX.
- **Your data stays with you,** in a file on your server. MineCord collects no statistics. [`SECURITY.md`](SECURITY.md) lists everything that leaves the server.

Also coming: a hub world that players arrive in.

## Help build it

You don't have to know Java. Translating, testing a Minecraft version and improving a guide all help.

- [Your first contribution](docs/FIRST_CONTRIBUTION.md), step by step
- [First tasks](docs/FIRST_TASKS.md) that are ready to pick
- [Rules for code](CONTRIBUTING.md)

## More

- **Help:** [`SUPPORT.md`](SUPPORT.md) and [`docs/TROUBLESHOOTING.md`](docs/TROUBLESHOOTING.md)
- **All documents:** [`docs/README.md`](docs/README.md)
- **What is done and planned:** [`docs/ROADMAP.md`](docs/ROADMAP.md) and [`CHANGELOG.md`](CHANGELOG.md)
- **Security problems:** report them privately, see [`SECURITY.md`](SECURITY.md)

The plugin's code is in [`plugin/`](plugin/), the launcher's in [`launcher/`](launcher/). [`backend/`](backend/) and [`supabase/`](supabase/) are a paused experiment that you don't need.

MIT licence, see [`LICENSE`](LICENSE).

NOT AN OFFICIAL MINECRAFT PRODUCT. NOT APPROVED BY OR ASSOCIATED WITH MOJANG OR MICROSOFT.
