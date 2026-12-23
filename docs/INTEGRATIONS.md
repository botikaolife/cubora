# Working with other plugins

Every connection is a module of its own, off at first, and none of the other plugins is needed. `/integrations` shows what was found and whether it is connected. A plugin that starts later, or is replaced while the server runs, is picked up by itself. If a new version of another plugin does not fit, that connection says so and everything else keeps working.

| Module | Needs | What it does |
|---|---|---|
| `vault` | Vault | Shops and other plugins use Minecord's money |
| `placeholders` | PlaceholderAPI | Minecord's values in other plugins, theirs in Minecord's chat format and tab list |
| `luckperms` | LuckPerms | Groups count as Minecord ranks; prefixes and suffixes in chat |
| `bedrock` | Floodgate or Geyser | Knows Bedrock players and tells them what to type where others click in chat |
| `worldedit` | WorldEdit or FastAsyncWorldEdit | A selection becomes the box of an arena or a mine |
| `regions` | WorldGuard | Claims, factions and random teleports stay out of regions |

Switch one on with `/settings set vault.enabled on`.

## Vault

- Balances stay in Minecord's database. Every payment by another plugin is in `/ecolog` as `VAULT`.
- When there is another money plugin too, `vault.prefer` decides whose money comes first. `/integrations` names the one in use.
- Amounts are rounded to cents, never in a player's favour. Minecord has no shared Vault banks and says so when a plugin asks.
- Vault wants an answer at once, so each payment is one short write to the database. A plugin that pays hundreds of times a second would slow the server.

## PlaceholderAPI

Put `%minecord_<name>%` in any plugin that knows PlaceholderAPI.

| Name | Shows |
|---|---|
| `balance`, `balance_raw` | Money, as `$1,250.50` or `1250.50` |
| `rank` | Rank from `ranks.yml`, while online |
| `clan`, `clan_tag`, `clan_role`, `clan_members` | Their clan |
| `group`, `group_ends` | Their heaviest permission group, and when a timed one ends |
| `playtime`, `playtime_hours` | Time played |
| `kills`, `deaths`, `kd`, `mob_kills`, `logins` | Statistics |
| `linked` | `yes` when a Discord account is linked |
| `homes` | How many homes they have |
| `platform` | `java` or `bedrock` |
| `top_1_name`, `top_1_balance` (up to 10) | The richest players |
| `module_<id>` | `on` or `off`, for example `module_economy` |

A name is empty while its module is off. Stored values are up to 30 seconds old, and can be empty for a moment right after a player joins.

The other way round, `%...%` from other plugins works in `chat.format`, `visuals.tab-header` and `visuals.tab-footer`. What players write is never filled in, so nobody can use a placeholder through chat.

## LuckPerms

Minecord has its own permission groups (`groups`, `/group`). Use one or the other: while LuckPerms is on the server, `groups` gives nobody anything, and its data stays.

Minecord reads from LuckPerms and never changes anything in it. Permissions always work, also without this module. The module adds two things:

- A LuckPerms group with the same name as a rank in `ranks.yml` gives that rank, with its limits.
- `{prefix}` and `{suffix}` in `chat.format`, for example `{prefix}{name}{suffix}: {message}`.

## Geyser and Floodgate

Menus work for Bedrock players as they are. Buttons in chat don't, so for requests (teleport, friends, parties, clans, duels, linking) they get the command to type. `/mckick` and the ban commands on Discord accept names that start with a dot. For the whitelist, use Floodgate's own `/fwhitelist`. There are no native Bedrock forms.

## WorldEdit and FastAsyncWorldEdit

Select two corners with the wand, then `/arena edit <name> selection` or `/mine selection` and `/mine create <name>`.

## WorldGuard

- Nobody claims a chunk with a region in it, with `/claim` or as a faction, unless they are a member of every region there (`regions.claims`).
- Random teleports never end in a region (`regions.random-teleport`).
- WorldGuard goes on protecting its regions by itself. Another protection plugin can do the same through the [API](API.md).

## What was tried

See [COMPATIBILITY.md](COMPATIBILITY.md) for which of these ran with the real plugin and which only with a stand-in.
