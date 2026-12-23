# MineCord

**One plugin for your Minecraft server, with a Discord bot inside it.** Homes, shops, clans, minigames, moderation, tickets and much more. Switch on what you want and leave the rest off.

Free and open source, for Paper 1.20.1 and newer.

> **Not released yet.** There is no finished download so far. You can build the plugin yourself and try it on a test server. The Minecraft side was tried with scripted test players. The Discord side has not been tried with a real bot yet.

## Choose how to run it

| | Launcher on your own computer | Only the plugin |
|---|---|---|
| **Status** | Coming, not ready to download | Works today, built from source |
| **Good for** | Playing with friends, without setting up a server by hand | A server at a hosting provider, or a Paper server you already have |
| **What you get** | An app that sets up the server, the plugin and the bot | One file, `minecord.jar`, for the `plugins` folder |
| **Who runs the server** | Your computer, so it must stay on while people play | Your provider, or the computer your server is on |
| **How to start** | Not yet possible | [Install the plugin](#install-the-plugin) |

Both use the same plugin. The Discord bot runs inside the Minecraft server, so it is online only while the server is.

## Install the plugin

You need a Paper server, and Java 17 or newer and Maven to build. [`docs/COMPATIBILITY.md`](docs/COMPATIBILITY.md) says which Java your Minecraft version needs.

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

The code is in [`plugin/`](plugin/). [`backend/`](backend/) and [`supabase/`](supabase/) are a paused experiment that you don't need.

MIT licence, see [`LICENSE`](LICENSE).

NOT AN OFFICIAL MINECRAFT PRODUCT. NOT APPROVED BY OR ASSOCIATED WITH MOJANG OR MICROSOFT.
