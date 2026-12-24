# Security policy

Report vulnerabilities privately through the repository's GitHub security advisory mechanism or the maintainers' published private contact route. Do not post exploitable details in public issues.

## Operator guidance

- Treat `plugins/Minecord/config.yml` as sensitive: it contains the Discord bot token and possibly role/channel/user IDs. Never commit or share it. Safer still, keep the token in the environment variable `MINECORD_TOKEN` and leave the line in the file as it is.
- Regenerate a Discord token immediately if it is exposed.
- Keep database backups private; they may contain player identifiers, links, economy and moderation records. Backups made with `/backup` leave out the bot token, but not this data. After a restore, the old data stays in a `before-restore-...` folder until you delete it.
- Use least-privilege Discord permissions and keep the bot role below only the roles it must manage.
- Give staff commands only to trusted roles and review cross-platform action logs.
- Configure retention for tickets, logs, moderation cases and transcripts. Do not collect player message content unless the relevant feature is enabled and disclosed.
- Protect linking flows with short expiry, one-time codes and rate limits. Never log link codes or secrets.
- Use HTTPS for any optional external integration and do not add a required hosted service without explicit review.

## What leaves the server

- Discord, when a bot token is set: what the modules you switch on post there.
- `mc-heads.net`, for the pictures of player heads on Discord. Discord loads them, and the address has the player's id in it. Player ids are public in Minecraft.
- The launcher asks Mojang (`sessionserver.mojang.com`, `textures.minecraft.net`) for the skins of the players on your server, to show their faces.
- When you press **Get an address** in the launcher, it runs the [program of playit.gg](https://github.com/playit-cloud/playit-agent) in a fixed version with a fixed checksum. Your friends' connections then go through playit.gg, which sees their addresses and yours. The server sees all of them as coming from your own computer, so banning by IP address does not work for them; ban by name.
- Nothing else. Cubora has no statistics, no update check and no server of its own.

## Other plugins

- A plugin that uses Vault or the [API](docs/API.md) can change balances, like any plugin on your server can change anything. Each change is in `/ecolog` with its source. `vault` is off until you switch it on, and `api.money-changes` can be switched off.
- Placeholders are only filled into texts that the owner wrote, never into chat.
- `/datamove` can overwrite balances and export everyone's data. Its files and the copies in `plugins/Minecord/datamove`, and `minecord-before-upgrade-*.db`, hold player data. Delete them when you no longer need them, also when you delete someone's data.
- [`docs/PERMISSIONS.md`](docs/PERMISSIONS.md) names the permissions to give to few people.

## Development guidance

Never commit tokens, credentials, personal database files, `.env` files or private test data. Validate all command arguments and component interactions. Re-check permissions at execution time, enforce target hierarchy, rate-limit expensive/public actions and audit sensitive changes without logging secrets.
