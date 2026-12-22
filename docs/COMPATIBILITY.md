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
| Vault 1.7.3, PlaceholderAPI 2.12.3, LuckPerms 5.5.95 | The real plugins with two scripted players on 1.20.1 and 1.21.11; started on 26.3 |
| WorldEdit 7.3.1 and WorldGuard 7.0.9 | The real plugins with two scripted players on 1.20.1 with Java 21, which these versions need |
| FastAsyncWorldEdit 2.16.3 and WorldGuard 7.0.17 | The real plugins with two scripted players on 1.21.11 |
| WorldEdit 7.4.7-beta-01, WorldGuard 7.0.22, Geyser 2.12.2 | The real plugins started on 26.3, without players |
| EssentialsX 2.20.1 and 2.22.1 | Money, a home and a warp made by the real plugin, taken over on 1.20.1 and 1.21.11 |
| Floodgate | A stand-in with the same methods; no Bedrock player has joined yet |

None of the real plugins was tried on 26.4.1.

Minecord has some of the same commands as EssentialsX and CMI. Running both works, but decide whose `/home` you want: switch off the module here, or the command there.

A version that is not listed can still work. Try it on a copy of your server and run `/minecord check`.
