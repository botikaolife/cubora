# Troubleshooting

Start with `/cubora check`. It works in the console too, and on Discord as `/ops check` for admins. It names what is wrong and what to do about it.

| Problem | What to do |
|---|---|
| Cubora does not start | Look for the first line with `[Cubora]` and `ERROR` in the console. Check that the server is Paper 1.20.1 or newer |
| "Database schema is newer than this plugin supports" | You put an older jar on a newer database. Use the newer jar, or see [UPGRADING.md](UPGRADING.md) |
| The bot is offline | The console says why at the start: a wrong token, or an intent that is not switched on in the Discord Developer Portal (Server Members and Message Content) |
| Slash commands are missing | Invite the bot again with the `applications.commands` scope. Commands of modules that are off don't exist |
| The bot can't give a role or change a name | Its own role must be above that role, and it needs the Discord permission |
| "... is turned off on this server" | Switch the module on: `/settings`, or `/settings set <module>.enabled on` |
| "You don't have permission" | [PERMISSIONS.md](PERMISSIONS.md) lists what each command needs |
| A player forgot their password, or "This name needs a code" | Launcher, Players, **Password code**, or `/password code <player>` in the console. See [LAUNCHER.md](LAUNCHER.md#online-mode-and-password-login) |
| Two plugins answer the same command | Switch the module off in one of them. `/cubora:home` always means Cubora's |
| Another plugin shows wrong money | `/integrations` says whose money is used. See `vault.prefer` |
| `%cubora_...%` stays as it is | Switch `placeholders` on; check the name in [INTEGRATIONS.md](INTEGRATIONS.md) |
| A setting in `config.yml` does nothing | `/settings` wins over the file. `/settings reset <name>` goes back to the file |
| The server is slow | `/health`, then try with single modules switched off. Block history and logs write the most |

## Asking for help

1. `/cubora report` writes `plugins/Cubora/support-report.txt`: versions, plugins, which modules are on, and the result of the check. It has no token, names, addresses or ids in it. Read it before you share it.
2. Open an issue with the report, what you did, what you expected and what happened, and the error from the console.
3. Never post `config.yml`, the database or your bot token. If a token got out, make a new one in the Developer Portal at once.
4. Security problems don't belong in an issue: see [SECURITY.md](../SECURITY.md).
