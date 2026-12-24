# Feature catalog

> This is a capability inventory, not a list of roadmap micro-tasks. The implementation sequence is the 12-job plan in `ROADMAP.md`. Keep the catalog concise and update it only when actual source behavior changes.


This catalog describes Cubora's target module inventory and the current foundations visible in the supplied repository. It is not a guarantee that every listed system is implemented, compiled or live-tested.

**Evidence labels:**
- `Present in source` — implementation appears in the current repository; build/live status may still be unknown.
- `Partial` — a useful subset exists, with material work remaining.
- `Planned` — roadmap target, not shipped behavior.
- `Optional integration` — separate adapter, disabled by default.

Every row below represents an independently toggleable user-facing module or a module family whose subfeatures must be independently configurable. Parent/category toggles may act as a master switch, but must not remove child-level control.

## Current foundations (verify status before changing)

| Area | Module(s) / behavior | Evidence |
|---|---|---|
| Minecraft basics | Homes, warps, spawn, TPA, back, RTP | Present in source; verification unknown |
| Economy | Balance, pay, baltop, ledger, admin economy tools | Present in source; verification unknown |
| Trading | Two-player trade with escrow-oriented flow | Present in source; verification unknown |
| Kits and ranks | Kits/cooldowns and rank-limit settings | Present in source; verification unknown |
| Moderation | Existing Minecraft mute/warn/freeze foundation | Partial; see feature audit |
| Profiles and logs | Player profile/stats/playtime/seen and activity log | Present in source; verification unknown |
| Announcements/protection | Rotating announcements and spawn protection | Present in source; verification unknown |
| Settings/setup | Module registry/settings, setup presets and GUIs | Present in source; verification unknown |
| Command gate | Each Minecraft module command is owned by one module (`CommandOwners`). While that module is off or failed to start, its commands (and aliases, incl. `minecord:` forms) are refused with one message, offer no tab completion and are hidden from players' command lists; lists refresh when a module is toggled. Managers are told the exact `/settings set <id>.enabled on`. Unowned: `/settings`, `/setup`, `/help`, `/minecord`, `/back`, `/ranks` | BETA-01; Maven green 2026-12-21; not live-tested |
| Module dependencies | `requires`/`suggests` in `ModuleCatalog`; switching on without a requirement or off under a running dependent is refused with the exact `/settings` command; blocked modules show "Not running: why". `/settings` lists needs, works-better-with, needed-by and commands. `/setup` warns and orders switches. Per-world command overrides via `gameplay.worlds.<world>.disabled-modules` | BETA-01; Maven green; not live-tested |
| Admin utilities (`adminutils`) | fly, gamemode, heal, feed, god, speed, repair, hat, workbench, anvil, enderchest, invsee (read-only without `.modify`), near, tpto, tphere; each command has its own switch and `.others` permission | BETA-02; Maven green; not live-tested |
| Social (`social`), mail (`mail`) | msg, reply, msgtoggle, ignore (also hides chat), nick (colours by permission), socialspy, each switchable; offline mail with unread notice, cap and expiry | BETA-02; Maven green; not live-tested |
| Chat (`chat`, `chatfilter`, `visuals`) | Rank-aware chat format, colours, local channel; filter for words, capitals, links and spam; MOTD and tab header/footer. All off by default | BETA-02; Maven green; not live-tested |
| Staff (`staff`) | Vanish, staff chat, maintenance (audited), restart countdown, whitelist request queue | BETA-03; Maven green; not live-tested |
| Bans and cases | `/kick`, `/ban`, `/tempban`, `/unban`, `/modhistory` in `moderation`; staff-level hierarchy checked at execution; bans enforced at pre-login; `reports` and `appeals` (needs moderation) modules; everything audited (`/audit`) | BETA-03; Maven green; not live-tested |
| Land and history (`claims`, `blocklog`) | Chunk claims with trust and pvp/explosions/containers flags; block break/place/container-open history with inspector, lookup and preview-then-confirm rollback that never overwrites later changes; retention. Both off by default | BETA-03; Maven green; not live-tested |
| Discord bot | Moderation, utility, leveling, community, tickets, automod and setup commands | Present in source; verification unknown |
| Discord community (MAJOR-II) | `verify`, `rolemenus`, `profiles`, `cases`, `antiraid`, `logs`, `tickets` (panels, forms, claims, assignment, transcripts, ratings, retention), `giveaways`, `suggestions`, `starboard`, `events`, `applications`, `voice`, `statusboard`. Each has a plugin-wide switch and a per-server switch (`/modules`); `/modules permissions` shows least-privilege guidance. Shared interaction router, timer thread, staff roles and audit trail. Migration v13 | MAJOR-II-01; Maven green 2026-12-21; not live-tested |
| Account linking | Minecraft/Discord link and unlink flow | Present in source; verification unknown |
| Chat bridge | Minecraft/Discord bridge with event switches | Present in source; verification unknown |
| Storage | SQLite and forward-only migrations | Present in source; migration/live status unknown |

Statuses say what is in source and what was tested; nothing here is live-verified unless it says so.

## Target Minecraft modules

| Module family | Independently toggleable capabilities |
|---|---|
| `adminutils` | Fly, gamemode, heal, feed, god, speed, repair, hat, workbench, anvil, ender chest, inventory inspection, nearby players, teleport staff tools |
| `social` | Private messages, reply, ignore, nickname, social spy, privacy controls |
| `mail` | Offline mail, inbox, unread state, expiry, notifications |
| `staff` | Vanish, staff chat, staff alerts, maintenance mode, whitelist queue, restart announcements |
| `groups` | Permission groups, inheritance, weights, prefixes/suffixes, world scopes, timed ranks, rank history (built: module `groups`) |
| `chat` | Global/local/staff channels, format, colors, mentions, item display, per-world routing |
| `chatfilter` | Word filter, links, caps, spam/repeat, flood thresholds, bypass roles |
| `homes` | Multiple homes, limits, rename, delete, visit rules, per-world support |
| `warps` | Public/private/rank warps, category, cost, cooldown and permissions |
| `teleport` | TPA, back, RTP, spawn, requests, safety checks, cooldowns and world rules |
| `economy` | Balance, pay, baltop, ledger, admin issuance and currency types |
| `rewards` | `/daily` reward with streak bonus and streak leaderboard |
| `banknotes` | `/withdraw` paper notes, each cashable once |
| `shop` | Server shop menu, `/sell`, sell tax |
| `bounties` | Escrowed bounties paid to the killer |
| `bank` | Bank account with daily interest |
| `auction` | Auction house: fixed price and bids, offline delivery |
| `jobs` | Jobs with levels, anti-farming rules, leaderboards |
| `quests` | Daily quests |
| `achievements` | One-time goals with rewards |
| `seasons` | Seasonal reward track |
| `crates` | Crates with published odds |
| `backpacks` | Personal storage |
| `trade` | Player trade, escrow, confirmation, timeout, cancellation and history |
| `shops` | Admin shops, player shops, sell, worth, taxes, restock and shop analytics |
| `auction` | Listings, bids, buy-now, fees, expiry, search, history and notifications |
| `hub` | Ready-made lobby world, clickable figures for game modes, endless parkour with records (built) |
| `worlds` | Several worlds on one server (survival, Lifesteal, hardcore, creative, plots, Skyblock, fun, Manhunt), each with its own features, rules and items (built) |
| `sounds` | Players hear sounds recorded in the launcher (built) |
| `twists` | A funny twist for a world, chosen or random: tiny or giant players, random drops, lava floor and more (built) |
| `manhunt` | Runners against hunters with a tracking compass, a new map each round (built) |
| `chestshops` | Player shops in chests and barrels: sell, buy, find, sales log (built) |
| `bank` | Accounts, deposits, withdrawals, optional interest and notes |
| `jobs` | Professions, tasks, reward rates, progression and anti-farm controls |
| `bounties` | Bounties, claim/cancel/expiry and leaderboards |
| `ranks` | Rank limits, timed ranks, promotions, perks and rank ladders |
| `claims` | Land claims, trust, flags, claim blocks, visual map and container protection |
| `blocklog` | Block/container history, rollback, restore and retention |
| `worlds` | World-specific settings, spawn, borders, rules and lifecycle helpers |
| `moderation` | Warn, mute, kick, ban, tempban, notes, freeze, appeal and case history |
| `reports` | Player reports, evidence references, staff assignment and resolution |
| `kits` | Kits, cooldowns, first join, rank gates and kit previews |
| `daily` | Daily/weekly rewards and streaks |
| `quests` | Objectives, progress, repeatability, rewards and menus |
| `achievements` | Milestones, unlocks, statistics and leaderboards |
| `crates` | Keys, configurable pools, previews, rolls and audit history |
| `graves` | Death storage, recovery, ownership, expiry and protection |
| `teams` | Parties, teams, clans, roles, bank, home and chat |
| `minigames` | Arenas, queues, spectators, player state snapshots and restore, team games (built: module `arenas`) |
| `visuals` | Tab, sidebar, nametags, MOTD, titles, boss bars, hologram integrations |
| `notifications` | In-game message/title/action bar and opt-in event notifications |
| `profiles` | Friends, Creator, Lifesteal, Survival, Hardcore, Creative, Factions, Skyblock, Prison, Minigames, Roleplay, Vanilla and Custom presets |

## Target Discord modules

| Module family | Independently toggleable capabilities |
|---|---|
| `bridge` | Chat, join/quit, death, advancement, server status and moderation bridge events |
| `builder` | Server setup, channel/role templates, themes, preview and safe re-apply |
| `welcome` | Welcome, goodbye, onboarding, autorole and linked-role behavior |
| `verify` | Button/modal verification, linked-account checks and safety gates |
| `moderation` | Ban, kick, timeout, warnings, purge, lock, slowmode and case history |
| `automod` | Spam, raid, mention flood, invite/link/word filters and escalations |
| `tickets` | Panels, forms, categories, claims, assignment, transcript, rating and retention |
| `logs` | Message, member, role, channel, voice, moderation and bot-action logs |
| `roles` | Button/select roles, reaction-role compatibility and role menus |
| `giveaways` | Entry rules, linked-player requirements, rerolls and winner audit |
| `polls` | Poll types, duration, anonymous/public mode and results |
| `suggestions` | Suggestions, voting, status and staff decisions |
| `starboard` | Reaction thresholds, exclusions and archived message controls |
| `leveling` | XP, anti-spam, roles, rewards and leaderboards |
| `applications` | Staff applications, forms, review and interview workflow |
| `events` | Scheduled events, reminders and participation tracking |
| `statusboard` | Server/player status, statistics channels and configurable refresh |
| `voice` | Temporary rooms, room owner controls and auto cleanup |
| `remote` | Minecraft server info, whitelist, announcements and permitted admin actions |
| `utility` | Reminders, embeds, forms, polls, role/channel tools and message templates |
| `notifications` | Cross-platform notification routing, opt-outs and quiet hours |

## Shared platform services

Identity/linking, permissions, ranks, economy, profiles, teams, moderation cases, event bus, notification router, audit trail, profile/preset engine, scheduler and data retention are shared capabilities. Shared services are not a reason to enable unrelated modules; only enabled modules should register externally visible behavior.

## Optional integrations

Each is a module of its own, off by default (only `api` is on), and the core works without all of them. Details: [INTEGRATIONS.md](INTEGRATIONS.md).

| Module | What it does | Evidence |
|---|---|---|
| `vault`, `placeholders`, `bedrock` | Money for other plugins; values both ways; Bedrock players | Present in source; tried with the real Vault and PlaceholderAPI, Floodgate only as a stand-in |
| `luckperms`, `worldedit`, `regions` | Groups as ranks and prefixes; selections; land kept free | Present in source; tried with the real plugins on Paper 1.20.1 and 1.21.11 |
| `api` | Service and events for other plugins, see [API.md](API.md) | Tried on Paper with a test plugin |
| `language` | German, Spanish, French and your own wording, see [TRANSLATING.md](TRANSLATING.md) | Tried on Paper; translations not checked by native speakers |
| `datamove` | EssentialsX and Vault import, CSV and JSON export | Tried on Paper |

`/minecord check` and `/minecord report` are always there. Not planned: optional metrics.

## Roadmap mapping

| Roadmap job | Catalog areas covered |
|---|---|
| BETA-01 | Settings, module lifecycle, profiles, dependencies, configuration and setup |
| BETA-02 | Minecraft admin utilities, social, chat, homes, warps, teleport, kits and presentation |
| BETA-03 | Staff, moderation, reports, claims, protection, logs, rollback, whitelist and operations |
| MAJOR-I-01 | Economy, trades, shops, auctions, bank, jobs, rewards, quests, achievements and crates |
| MAJOR-II-01 | Discord builder, onboarding, verification, moderation, automod, tickets, roles and community |
| MAJOR-III-01 | Account linking, shared profiles, rank/role sync, moderation, economy and notifications |
| MAJOR-IV-01 | Editable presets and mode-specific feature packs |
| MAJOR-V-01 | Friends, parties, teams, clans and guilds |
| MAJOR-VI-01 | Events, arenas, minigames, tournaments and seasonal activities |
| MAJOR-VII-01 | Automation, scheduler, custom commands, menus and owner templates |
| MAJOR-VIII-01 | Monitoring, security, backups, audit, retention and analytics |
| MAJOR-IX-01 | Optional integrations, API, localization, portability and release readiness |

All catalog items remain targets unless their evidence label says they are present or partial in source. Being listed here does not mean implemented, built or live-verified.
