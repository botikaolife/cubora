# Roadmap

One row = one session = one 5-hour window with time left for tests and docs. Rows were pre-split into **(1) pure model + tests, (2) service + wiring, (3) surface + docs**. If a row still looks too big when you start it, split it here first, then build only the first part.

History: rows 0-12 are done (see `archive/ROADMAP_V4.md` and `archive/STATUS_THROUGH_12B.md`; evidence level per feature is in `FEATURE_AUDIT.md`). Status labels: `Planned`, `In progress`, `Implemented (untested)`, `Compiles`, `Unit tested`, `Integration tested`, `Verified live`.

## Order of work (why)

You said it looks bad and you want shops, auction house, VIP and teams, a great Discord builder, and CPS and sumo. So: **look first** (everything later is built on it), then the builder, then money, then ranks and teams, then minigames, then the rest.

`V0` (owner build check) then **D1 to D5** (Minecraft look) then **D6 to D9** (Discord look and builder) then **E1 to E6** (shops, auction) then **R1 to R4** (permissions, VIP, role sync) then **M1 to M4** (CPS, sumo) then **R5 to R7** (chat, teams) then H, S rows, then **L**.

## Sizing contract (every row)

Touch at most about 15 files and 1,500 new lines. Pure logic gets unit tests. Bukkit/JDA parts follow the design systems. The row ends with docs updated and the exact next row named. Never start the next row.

## Track V: verify (owner + small fixes)

| ID | Scope | Done when |
|---|---|---|
| V0 | Owner runs `cd plugin && mvn -B verify`, pastes the result line into `BUILD_LOG.md`. Session only fixes compile or test errors, no features | Build green, or every error fixed |
| V1 | Live pass 1 on a throwaway Discord guild: link, bridge both ways, start/stop notices, `/setup` build, `/rules`, tickets. Fix bugs found | Checklist in `TEST_CHECKLIST.md` ticked, fixes merged |
| V2 | Live pass 2 on a test server with 2 players: homes, warps, tpa, rtp, economy, **trade with `kill -9`**, kits, ranks, moderation, restart persistence | Same |
| V3 | Hardening: replace `printStackTrace` and `System.out` with the plugin logger (10 places, incl. `ConfirmManager`) | `grep` finds none |

## Track D: design revamp (do first)

| ID | Scope | Done when |
|---|---|---|
| D1 | `ui/` package, pure: `Palette` (config-driven), `Fmt` (money, compact numbers, durations, distance), `MsgKind` (success/info/warn/error with icons), `Sounds` map, `Icons` catalog (module to material + color). Replaces `game/util/Msg` internals, keeps its API | Unit tested; every `Msg` call site compiles unchanged |
| D2 | GUI kit v2 in `game/gui`: `Frame` (54/36/27, border color per module, header item, nav row at fixed slots), `Paged<T>`, `ConfirmDialog`, `ChatPrompt` (text input with cancel/timeout), lore builder (3 blocks, wrap 34). Layout math is pure and tested | Layout tests pass; one demo menu (`/help`) uses it |
| D3 | Migrate `/help`, `/settings`, `/setup`, `/ranks` menus to the kit | No `Material.GRAY_STAINED_GLASS_PANE` filler left in them |
| D4 | Migrate homes, warps, kits, trade, profile/stats menus | Same; confirms on delete/spend |
| D5 | Migrate all command replies to `MsgKind` (audit every `sendMessage`), clickable TPA/trade buttons, action-bar countdowns | `grep` finds no raw `§`/`ChatColor` outside `ui/` |
| D6 | Discord embed kit `commands/ui`: `Embeds` (kinds, colors, footer, skin thumbnail), `Pager` (Prev/Next buttons), error/success/info helpers. Convert the 20 most used commands (help, link, stats, rank, leaderboard, serverinfo, userinfo, players, server status, warn/warnings, ticket, rules, poll, suggest, bridge, setup...) | Embed field limits unit tested; commands use the kit |
| D7 | Theme v2 **model** (see `DESIGN_DISCORD.md`): `decor`, separator roles, ladders, channel `preset`, `post`, bindings, version. Loader accepts v1 and v2. Convert the 5 themes to v2 | Migration + schema tests |
| D8 | Builder v2 **service**: apply presets (full permission matrix), create ladders and separators, post and pin welcome/rules/server-info embeds (idempotent, edits its own message), name decoration. Preflight updated for new limits | Fake-guild harness test + summary view updated |
| D9 | New themes pack: Survival, SMP, PvP, Skyblock, Minigames, Creative, Community, Minimal (8 themes, each 25+ channels, staff + VIP ladders). Preview shows an indented channel tree in the embed | Every theme passes planner + preflight tests |

## Track E: economy 2.0

| ID | Scope | Done when |
|---|---|---|
| E1 | Shop **model**: `shops.yml` (categories, items, buy/sell price, per-rank discount, stock optional), strict parser, `/worth` data. Pure | Parser + price tests |
| E2 | `shop` and `sell` modules: `/shop` GUI (categories, search, quantity picker, confirm), `/sell hand|all`, `/worth`, ledger entries | Wired to economy transaction; no dupes in tests |
| E3 | Player shops: model + store (migration), `/pshop create|stock|price|remove`, GUI storefront, escrow reusing the trade pattern, tax setting | Escrow tests, crash-safe |
| E4 | Auction **model + store** (migration): listing, bid, buy-now, fee, expiry rules, history | Rules unit tested on real SQLite |
| E5 | Auction **service**: expiry task, offline collect (claim box), anti-snipe extension, refunds, ledger | Concurrent bid test |
| E6 | `/ah` GUI + commands (browse, search, category, sell, my listings, history), auction announcements to Discord (`#auctions`) | Menus follow design system |
| E7 | Extras: `/withdraw` banknotes, bank with interest, extra currencies (gems/tokens), economy report | Each behind its own toggle |
| E8 | Optional compatibility: Vault provider, PlaceholderAPI expansion (both off by default) | Third-party plugin can read balance |

## Track R: ranks, permissions, VIP, teams, chat

| ID | Scope | Done when |
|---|---|---|
| R1 | Groups **model**: groups, inheritance, weight, prefix/suffix/color, per-world nodes, wildcard rules, timed membership. Pure | Resolution tests (inheritance, cycles, negation) |
| R2 | Groups store (migration), permission attachment service (no external plugin), `/rank` admin commands, editor GUI, import of existing `minecord.rank.<n>` | Player perms resolve live; reload-safe |
| R3 | VIP: timed ranks with expiry task, `/vip` perks menu, rank-up ladders with prices, join perks, console grant command for store plugins | Expiry tested |
| R4 | Discord role to rank sync (old phase 14), both directions, uses `/link`; conflict rules documented | Role change reflects in game and back |
| R5 | `chat` module: formats, name colors, channels (global/local/staff), mentions, `[item]`, emoji shortcodes; `chatfilter` (words, spam, caps, links). Bridge uses the formatted name | Formatter unit tested |
| R6 | Teams **model + store** (migration): create, invite, roles, bank, team home, friendly fire flag, limits by rank | Rules + store tests |
| R7 | Teams **service + surface**: `/team` commands and GUI, team chat, Discord role + private channel created and deleted with the team (uses builder v2 presets) | Idempotent, cleanup on disband |

## Track M: minigames

| ID | Scope | Done when |
|---|---|---|
| M1 | Framework **model + store**: arena definition, game state machine (WAITING, COUNTDOWN, RUNNING, ENDING), queue, **crash-safe save/restore** of inventory, location, gamemode, effects (restored on next join if the server died), rewards and stats tables | State machine and restore tests |
| M2 | Framework **service + admin surface**: `/mg` commands, arena wizard in GUI, lobby, leaderboard store, reward hook, spectate | One dummy game runs end to end |
| M3 | **CPS duel**: `/cps <player>` challenge with Accept/Deny buttons, 3-2-1 countdown, **10 seconds** of clicking, live count on the action bar, sound per click milestone, winner title, rematch button, result posted in chat and Discord. Left-click CPS counted from interact/animation events with an anti-spoof cap (default 25 CPS, flagged above), `/cps solo` practice, `/cps top` leaderboard, `/cps stats` | CPS counting and winner rules unit tested; tie handling defined |
| M4 | **Sumo**: `/sumo <player>` duel or queue to an arena platform, best of 1/3/5, knockback only, fall = round lost, optional money wager, spectators, inventory restored, win/loss stats and ELO-ready results | Round logic tested; `kill -9` mid-match restores both players |
| M5 | Pack 1: Spleef, TNT Run, Parkour race (each small, sharing the framework) | Each a module |
| M6 | Ranked: ELO, seasons, tournaments (bracket), Discord announcements | Bracket logic tested |

## Track H: Discord platform

| ID | Scope | Done when |
|---|---|---|
| H1 | `verify`: button verification, Unverified role, optional "must be linked" gate | Panel is idempotent |
| H2 | `tickets` v2: panel with categories, claim, close with reason, transcript file, rating | Transcript size-bounded |
| H3 | Button roles and self-assign panels | Hierarchy checks |
| H4 | Logs v2: message edit/delete, joins, role/voice changes, mod actions, per-event switches | Rate-limited |
| H5 | Giveaways, polls v2, Discord scheduled events, reminders | Winner draw tested |
| H6 | Status board: live embed (players, TPS, version, uptime) and stat voice channels; leaderboards channel | Updates bounded to Discord rate limits |
| H7 | Leveling v2 (role rewards, voice XP, level-up embed) merged with Minecraft progression (old 15A1) | One XP model |
| H8 | Starboard, suggestions v2 (vote buttons, statuses), staff applications (modal forms) | Modals tested |
| H9 | Discord side of economy: `/balance` `/pay` `/baltop` `/ah` | Uses linked account |
| H10 | **Hosted-bot readiness audit**, then split: every store keyed by guild id, per-guild rate-limit queue, command registration at scale, sharding, privacy (`/privacy export|delete`), abuse limits, hosting guide | Written audit with a fix list |
| H11 | Theme export/import share codes | Round-trip test |
| H12 | `/setup quick` (3 questions to preview to build) | Works from zero state |
| 13A | Discord server admin UI review: tiers, confirms, audit | (old row, kept) |
| 13B | Remote command UIs and a staff-only `console` channel | (old row, kept) |

## Track S: server essentials (each row is one toggleable module)

| ID | Scope | Done when |
|---|---|---|
| S1 | `adminutils` + `tpadmin`: fly, gm, heal, feed, god, speed, repair, hat, workbench, anvil, enderchest, invsee, near, tp, tphere, tppos, top | Each command permission-gated, in `/help` |
| S2 | `msg`, `mail`, `nick`, `ignore`, `socialspy` | Offline mail stored |
| S3 | `bans` (ban, tempban, IP ban, GUI), `vanish`, staff chat, maintenance mode, `/lag`, restart scheduler, backups with retention | Backup restore documented |
| S4 | `worlds`: create/import/tp/delete, per-world flags, borders | Survives restart |
| S5 | Claims **model + store**: claim shape, trust levels, flags, size by rank, block purchase | Overlap tests |
| S6 | Claims **service + surface**: listeners, golden-shovel tool, map, GUI | Protection verified in listener tests |
| S7 | `flags` and `blocklog` (CoreProtect-lite with bounded retention and rollback) | Rollback tested |
| S8 | Visuals: tab, sidebar, nametags, boss bar, holograms, welcome title, MOTD, portals | Per-rank templates |
| S9 | Gameplay extras: daily rewards (old 15A2), crates, jobs, bounties, quests, graves, vote hook | One per toggle |
| S10 | `perf`: entity limiter, mob stacker, chunk cleaner, auto-restart | Off by default |

## Track L: release

| ID | Scope | Done when |
|---|---|---|
| L1 | Full test pass, `plugin.yml` permission audit, config migration check, bStats opt-in | `mvn verify` green, checklist ticked |
| L2 | Release jar, rollback and migration notes, Modrinth/Hangar/Spigot page copy | Tagged release workflow run |
| L3 | `i18n`: language files, per-player language | English + one more |
| L4 | Public docs site (GitHub Pages) generated from `docs/` | Live link |

Row 14 (old) is R4. Rows 15A1 and 15A2 (old) are H7 and S9. Row 15B (old) is M1-M6. Row 16 (old) is L1-L2.
