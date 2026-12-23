# Cubora Launcher

An app for Windows, macOS and Linux that sets up a Minecraft server with Cubora and its Discord bot on your own computer. You don't need to know anything about servers.

If your server is at a hosting provider, you don't need the launcher, only the plugin: see [INSTALL.md](../INSTALL.md).

## What you need

- 64-bit Windows 10 or newer, macOS, or Linux
- 8 GB of memory, better 16 GB if you play on the same computer
- About 2 GB of free disk space, more as the world grows
- Minecraft: Java Edition for everyone who joins

## Install it

The app is not signed with a paid certificate, so Windows and macOS warn about it. Only go on if you downloaded it from this repository; `launcher-checksums.txt` beside the download has the checksums.

- **Windows:** open `MineCord-Launcher-Windows.exe`. At "Windows protected your PC" press **More info**, then **Run anyway**.
- **macOS:** the download is coming soon. When it is there: open the `.dmg` (`arm64` for Apple chips, `x64` for Intel) and drag the app to Applications. If macOS refuses to open it, go to System Settings, Privacy & Security, and press **Open Anyway**.
- **Ubuntu, Debian, Mint:** open `MineCord-Launcher-Linux.deb`, or `sudo apt install ./MineCord-Launcher-Linux.deb`.
- **Other Linux:** make `MineCord-Launcher-Linux.AppImage` executable and open it.

## Set up a server

1. Choose **On this computer**.
2. Pick a server style, such as Friends or Survival, and a Minecraft version. Every feature can be changed later.
3. Enter your Minecraft name, the one you play with. You become the operator.
4. Connect a Discord bot, or skip it. The app shows how to make one.
5. Choose the folder and memory, read and accept the Minecraft EULA, press **Install**, then **Start**.

After the setup, the **Players** page decides who may join and who is an operator, and the **World** page sets the time, the weather, the difficulty and a few game rules.

On the same computer you join with the address `localhost`. The page **How friends join** explains the rest.

## Good to know

- The server and the bot are on while the launcher is open. Closing it saves and stops the server. The computer does not fall asleep while the server runs.
- Changes on the Features page work at once while the server runs. While it is off they wait for the next start.
- The bot token is stored encrypted by Windows, macOS or the key ring of your Linux desktop. Without a key ring it is in a file only your user can read. It never goes into the server folder or a backup.
- A backup holds worlds, plugins and settings. Restoring keeps what was there in a folder beside the server. Backups are on the same disk, so copy important ones elsewhere.
- The launcher sends no statistics. It contacts papermc.io (Paper), adoptium.net (Java), discord.com (your bot) github.com (updates) and Mojang (the faces on the Players page, asked by account id), when it needs something there. Paper itself also contacts Mojang.
- To move an existing server, set up a new one and copy your world folders over the new ones while the server is off.

## When something does not work

| Problem | What to do |
|---|---|
| The server does not start | The Console page says why in its last lines |
| "Something else already uses port 25565" | Another Minecraft server is running. Close it, or change the port under Server settings |
| Friends at home can't join | Allow Java in the firewall, and check that everyone has the same Minecraft version |
| Friends elsewhere can't join | They need another address than those at home: see How friends join |
| "You are not whitelisted" | Add the name on the Players page |
| The bot stays offline | Discord bot page, **Check the bot** |
| The AppImage does not open | Use the `.deb`, or start it with `--appimage-extract-and-run` |

More in [TROUBLESHOOTING.md](TROUBLESHOOTING.md).

## Work on it

Needs Node.js 22 or newer.

```bash
cd launcher
npm ci
npm run plugin -- /path/to/minecord.jar   # or build the plugin first and leave out the path
npm start
npm test
npm run dist                               # installers for the system you are on, in dist/
```

Windows installers are built on Windows and macOS ones on a Mac; the workflow **Launcher installers** does all three. The code is described in [CODE_MAP.md](CODE_MAP.md).
