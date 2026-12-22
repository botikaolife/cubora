# Compatibility

## Server

| Minecraft (Paper) | Java | State |
|---|---|---|
| 1.20.1 | 17 | Supported, oldest version. Tried with test players |
| 1.20.2 to 1.21.10 | 17 or 21 | Should work, not tried |
| 1.21.11 | 21 | Supported. Tried with test players |
| 26.1.1 to 26.2 | 25 | Should work, not tried |
| 26.3 | 25 | Supported. Started and tried from the console, no players |
| 26.4.1 | 25 | Early Paper builds. Started and tried from the console, no players |
| Older than 1.20.1 | | Not supported |

- **Paper only.** Forks such as Purpur and Pufferfish are close to it but were not tried. Spigot and CraftBukkit lack parts Minecord needs. Folia is not supported.
- One jar for all versions. It is Java 17 bytecode, built against the API of 1.20.1.
- Behind Velocity or BungeeCord, install Minecord on the Paper servers, not the proxy. Each server has its own data.

## Discord

Built with JDA 5.6.1. The bot runs inside the server and is offline when the server is. It uses 99 of the 100 slash commands Discord allows for a bot.

## Storage

SQLite, in `plugins/Minecord/minecord.db`. MySQL and other databases are not supported. One server per database file.

## Other plugins

| Plugin | Tried with |
|---|---|
| Vault, PlaceholderAPI, Floodgate | A stand-in with the same methods, on all four versions above |
| LuckPerms, WorldEdit, FastAsyncWorldEdit, WorldGuard, Geyser alone | Not on a server yet |
| EssentialsX import | Files in EssentialsX's format, not from a real server |

Minecord has some of the same commands as EssentialsX and CMI. Running both works, but decide whose `/home` you want: switch off the module here, or the command there.

A version that is not listed can still work. Try it on a copy of your server and run `/minecord check`.
