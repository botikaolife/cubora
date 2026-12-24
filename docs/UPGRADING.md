# Updating Cubora

1. Read the section for the new version in [CHANGELOG.md](../CHANGELOG.md).
2. Make a backup: `/backup create`, or stop the server and copy `plugins/Cubora`.
3. Stop the server, replace the plugin's `.jar` file, start it. Don't use `/reload` or plugin managers for this.
4. Run `/cubora check`.

## From 1.0.0-beta.1 or beta.2

The plugin's file, folder, command, permissions and placeholders got the name Cubora after beta 2. Cubora moves everything over by itself at the first start: the data folder, the database, what your files say, permission groups and items such as banknotes.

- **Delete the plugin's old `.jar` file** when you put the new one in. If both are there, Cubora stays off and says which file to delete. The launcher does this for you.
- **LuckPerms and other permission plugins:** what you gave under the old name goes on working for players when they join. Give new permissions as `cubora.…`.
- **Other plugins' files are yours:** change the placeholders in them, for example in a scoreboard, to `%cubora_…%`.
- **Worlds you made before** (hub, plots, islands) keep their folder name.
- **Plugins that use the API** have to be built again: the classes start with `Cubora` now, and `CuboraApi.VERSION` is 2.

## What happens to your data

- The database upgrades itself at the first start. Steps are only ever added, and each one either happens completely or not at all.
- Before that, Cubora writes a copy next to it: `cubora-before-upgrade-v<number>.db`. If the copy can't be written, for example because the disk is full, nothing is changed and Cubora does not start.
- Your `config.yml`, `kits.yml` and other files are never overwritten. New options work with their defaults, also when they are missing from your file.
- A new version may add modules. They are off until you switch them on, unless the changelog says otherwise.

## Going back

An older version refuses to open an upgraded database, so that it can't damage it. To go back:

1. Stop the server and put the old jar back.
2. Move `cubora.db`, `cubora.db-wal` and `cubora.db-shm` out of the folder.
3. Rename `cubora-before-upgrade-v<number>.db` to `cubora.db`.

What happened after the update is lost for Cubora, for example payments and claims.

When the update has proved itself, delete the copy. It holds player data, also of people whose data you delete later.

## Moving from other plugins

`/settings set datamove.enabled on`, then:

- `/datamove essentials` shows the homes, warps and balances in `plugins/Essentials`. EssentialsX does not have to run.
- `/datamove vault` shows the balances of any money plugin behind Vault that is running now.

Nothing is written until you add `confirm`. Players who already have a balance, home or warp of that name in Cubora keep it, unless you add `replace`. Tip: do this before players join with Cubora, or they already have a starting balance. A copy of the database from before is in `plugins/Cubora/datamove`.

Not taken over: kits, mail, nicknames, jails, bans and time played.

## Taking your data with you

`/datamove export csv` or `json` writes players with balances and statistics, homes, warps, claims and clans to `plugins/Cubora/datamove`. Discord ids, notes, messages and punishments are left out. For everything, take the SQLite file itself.
