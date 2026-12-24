# Settings in three places

The launcher, Minecraft and Discord change the same settings. What you change in one is what the other two show.

| | Launcher | Minecraft | Discord |
|---|---|---|---|
| Features of the whole server and their settings | Features | `/settings` | `/settings` |
| Rules and features of one world | Worlds | `/settings`, `/worlds set` | `/settings` |
| Channels, roles, welcome, log, AutoMod and more of a Discord server | Features > Your Discord | `/settings discord` | `/setup`, `/modules` and the command of each feature |
| `server.properties` (difficulty, view distance and others) | Server settings | no | no |
| Things posted in a channel: ticket panel, verify button, role menus | no | no | the command of each feature |

## Who may

- **Minecraft:** `minecord.settings`; for worlds also `minecord.worlds.admin`. Operators have both.
- **Discord:** the admin server tier (`server-admin` in `config.yml`), checked again on every click.
- Every change is in `/audit`, with who made it.

On Discord, features that give rights, run commands or hold what players trust the server with can be looked at but not changed. An admin of the Discord server must not be able to give themselves more than the owner did. The list is `GUARDED` in `cross/SettingsOnDiscord.java`. To take `/settings` away from Discord altogether, switch the feature `discordsettings` off.

## Console format

The launcher talks to the plugin through the server console. An older or newer launcher has to understand the answers, so only add to them.

`settings discord json` answers with one line:

```
Cubora discord: {"version":1,"connected":true,"servers":[{"id":"…","name":"…"}]}
```

`settings discord json <server id>` answers with one line about that server, or with a `failed` line:

```
Cubora discord server: {"id":"…","channels":[…],"categories":[…],"roles":[…],"groups":[…]}
```

- A channel has `id`, `name`, `post` (the bot can write there) and `staff` (and not everyone can read it). A role has `id`, `name` and `give` (the bot may hand it out).
- A group has `id`, `name`, `about`, `running` (false when the feature is off for the whole server) and `options`.
- An option has `key`, `name`, `about`, `value`, `fallback` (the default) and `type`: `switch` (`on` or `off`), `number` (`min`, `max`), `choice` (`choices`), `text` (`max`), `channel`, `category`, `role`, `channels` or `roles`. The last two hold ids with commas between them. `use` says which channels or roles fit: `any`, `post`, `staff` or `give`.

`settings discord set <server id> <key> [value]` changes one; without a value it goes back to the default. A new line in a text is written as `\n`. The answer is one line:

```
Cubora discord done: Welcome channel: #hello.
Cubora discord failed: The bot can't write in #hello.
```

The features and their settings come from `settings list`, and the worlds from `worlds json` ([WORLDS.md](WORLDS.md)).
