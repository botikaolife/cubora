# Installing MineCord

MineCord currently ships as a Paper plugin with an embedded JDA Discord bot. The bot runs inside the Minecraft server process, so Discord features are available while that server process is online.

## Requirements

- A Paper server, 1.20.1 or newer. Paper 26.4 is still alpha, so support there is best effort.
- The Java version your Paper needs: 17 for 1.20.1 to 1.20.4, 21 for 1.20.5 to 1.21.11, 25 for 26.x. One jar covers them all.
- JDK 17 or newer to build from source.
- Maven to build from source.
- A Discord application and bot token only if you want Discord integration.

## Build from source

```bash
cd plugin && mvn -B -q verify
```

The packaged jar is `plugin/target/minecord.jar`.

## Create a Discord bot (optional)

1. Create an application in the [Discord Developer Portal](https://discord.com/developers/applications).
2. Create its bot user and copy the token into the server's MineCord config. Never commit or share the token.
3. Enable only the privileged gateway intents required by the Discord modules you enable. Existing prefix-command behavior and member/role features may need Message Content and Server Members intents respectively; see the current Discord feature implementation before disabling an intent.
4. Invite the bot with `bot` and `applications.commands` scopes. Grant only the permissions required by enabled features.
5. Place the bot's role above roles it must manage. Discord role hierarchy can prevent role assignment or nickname actions even when a permission is granted.

## Install on the server

1. Stop the Paper server.
2. Copy `minecord.jar` into `plugins/`.
3. Start the server once to create `plugins/Minecord/config.yml` and the local database.
4. Configure the bot token if Discord is being used, and configure only the features you need.
5. Restart the server after changing settings that are not documented as live-reloadable.
6. Check console output for actionable configuration or connection errors.

## Data and backups

MineCord's current local database is stored under `plugins/Minecord/`. Back up the entire MineCord data directory before upgrades ([`docs/UPGRADING.md`](docs/UPGRADING.md)). When the server is running, SQLite may also have WAL/SHM sidecar files; stop the server or use a consistent backup procedure before copying the database.

Disabling a module should retain its data. Do not manually delete tables or configuration keys to turn a feature off.

## Profiles and modules

The target product includes editable presets for Friends SMP, Creator/YouTuber SMP, Lifesteal, Survival, Hardcore, Creative/Building, Factions, Skyblock, Prison, Minigames, Roleplay and Custom. Not every preset or module is available in the current early-stage build. Check `docs/ROADMAP.md` and `docs/FEATURE_CATALOG.md` before planning a production setup.

## Before you open the server

Run `/minecord check`. It looks at Java, the Paper version, the bot, accounts, backups, the database, disk space and other plugins, and says what to do. More help is in [`docs/TROUBLESHOOTING.md`](docs/TROUBLESHOOTING.md).

## Troubleshooting

- **Bot does not connect:** verify token, bot invitation, intents and network access. Do not paste the token into a support issue.
- **Slash commands missing:** check bot application-command scope, console logs and enabled modules.
- **Permission action refused:** check both MineCord permission nodes and Discord role hierarchy/permissions.
- **Upgrade issue:** restore the pre-upgrade backup and report the migration error. Do not repeatedly retry a failing migration on production data.
