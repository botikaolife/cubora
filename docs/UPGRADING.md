# Updating Minecord

1. Read the section for the new version in [CHANGELOG.md](../CHANGELOG.md).
2. Make a backup: `/backup create`, or stop the server and copy `plugins/Minecord`.
3. Stop the server, replace `minecord.jar`, start it. Don't use `/reload` or plugin managers for this.
4. Run `/minecord check`.

## What happens to your data

- The database upgrades itself at the first start. Steps are only ever added, and each one either happens completely or not at all.
- Before that, Minecord writes a copy next to it: `minecord-before-upgrade-v<number>.db`. If the copy can't be written, for example because the disk is full, nothing is changed and Minecord does not start.
- Your `config.yml`, `kits.yml` and other files are never overwritten. New options work with their defaults, also when they are missing from your file.
- A new version may add modules. They are off until you switch them on, unless the changelog says otherwise.

## Going back

An older version refuses to open an upgraded database, so that it can't damage it. To go back:

1. Stop the server and put the old jar back.
2. Move `minecord.db`, `minecord.db-wal` and `minecord.db-shm` out of the folder.
3. Rename `minecord-before-upgrade-v<number>.db` to `minecord.db`.

What happened after the update is lost for Minecord, for example payments and claims.

When the update has proved itself, delete the copy. It holds player data, also of people whose data you delete later.

## Moving from other plugins

`/settings set datamove.enabled on`, then:

- `/datamove essentials` shows the homes, warps and balances in `plugins/Essentials`. EssentialsX does not have to run.
- `/datamove vault` shows the balances of any money plugin behind Vault that is running now.

Nothing is written until you add `confirm`. Players who already have a balance, home or warp of that name in Minecord keep it, unless you add `replace`. Tip: do this before players join with Minecord, or they already have a starting balance. A copy of the database from before is in `plugins/Minecord/datamove`.

Not taken over: kits, mail, nicknames, jails, bans and time played.

## Taking your data with you

`/datamove export csv` or `json` writes players with balances and statistics, homes, warps, claims and clans to `plugins/Minecord/datamove`. Discord ids, notes, messages and punishments are left out. For everything, take the SQLite file itself.
