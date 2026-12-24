# Cubora master roadmap — 12 meaningful jobs

Cubora is an open-source **all-in-one Minecraft server platform and Discord bot**. This roadmap is the product direction, not a statement that planned features already exist. Preserve existing source and owner work; extend the implementation rather than rewriting working systems for style.

## How to read this roadmap

- Work is grouped into 12 jobs: three in `BETA` and one in each `MAJOR` band.
- Each job has a status line. "Implemented in source" means the code exists and the tests pass. It does not mean the job was live-tested or released.

## Product-wide acceptance rules

1. Every user-facing module is independently toggleable. Meaningful subfeatures, commands, Discord event handlers, notification destinations, automation rules and integrations need their own switches when independent control makes sense.
2. A disabled feature must not register commands, listeners, tasks, Discord handlers, scheduled work or outward behavior. Disabling retains all data; re-enabling restores the feature.
3. Module dependencies must be declared and validated. A profile may enable only the required shared services; disabled features must not produce side effects.
4. Server profiles are editable starting configurations, not separate codebases or locked modes. Any combination of features must remain possible.
5. Minecraft and Discord share services where useful, but every cross-platform action rechecks actor permissions, validates linked identity, respects rate limits and creates an audit record.
6. Deliver usable end-to-end slices, not dead controls, placeholder commands or broad refactors without player/owner value.
7. Keep the default one-plugin + embedded Discord bot installation. Optional integrations must not be required for core use.
8. Be honest about limitations: Cubora does not replace advanced anticheat, full WorldEdit/FAWE, proxy orchestration or hosting infrastructure unless explicitly implemented.

---

# BETA — Make the core platform dependable and useful

## BETA-01 — Core platform, module toggles and setup foundation

**Outcome:** Owners can install Cubora, understand what is enabled, configure a server profile, and reliably turn modules on or off without losing data.

**Job scope:**
- Consolidate the existing module registry/settings/lifecycle patterns; reuse current implementations rather than replacing them wholesale.
- Enforce master and child toggles for commands, listeners, scheduled tasks, Discord handlers and notification/event outputs.
- Add dependency validation, useful enable/disable errors, safe defaults and retained-data behavior.
- Make setup/profile application previewable and reversible at the configuration level; profiles remain editable.
- Provide a clear module overview/help surface and configuration validation.

**Done when:** module state has one clear source of truth; disabled features have no outward behavior; disabling does not delete data; dependency failures are understandable; and an owner can configure the server without editing Java.

**Status:** IMPLEMENTED IN SOURCE (2026-12-21) — command gate, declared dependencies with validation, module overview with reasons/needs/commands, dependency-aware setup, per-world command overrides. Maven green; not live-tested.

## BETA-02 — Complete everyday Minecraft experience

**Outcome:** A normal SMP can handle common player and administrator needs without a pile of basic utility plugins.

**Job scope:**
- Round out player/admin utilities: fly, gamemode, heal, feed, god, speed, repair, hat, workbench/anvil/ender chest, inventory/ender-chest inspection and safe staff teleport tools.
- Complete homes, warps, spawn, TPA, back, RTP, cooldowns, world restrictions and safety checks.
- Complete social foundations: private messages, reply, ignore, nickname, mail, friends/privacy controls and optional social spy.
- Improve chat channels, rank formatting, filters, tab/sidebar/MOTD and discoverable Minecraft GUIs.
- Reuse existing kits, economy and rank foundations; avoid duplicate implementations.

**Done when:** the selected everyday features work end-to-end, are permission-gated, independently toggleable and discoverable in-game.

**Status:** IMPLEMENTED IN SOURCE (2026-12-21) — `adminutils`, `social`, `mail`, `chat`, `chatfilter`, `visuals`, teleport blocked worlds. Groups and timed ranks came later (see the follow-up at the end); sidebar and nametags are not built. Maven green; not live-tested.

## BETA-03 — Server administration, moderation and protection

**Outcome:** Owners and staff can manage access, behavior, land and investigations from one coherent toolkit.

**Job scope:**
- Staff vanish/chat/alerts, maintenance, whitelist requests, scheduled restart warnings and staff bypass rules.
- Unified moderation actions, punishment history, player reports, evidence references, appeals and staff case review.
- Land claims, trust, flags, container/build protection, block/container history and safe rollback previews.
- Multi-world settings, per-world overrides, retention controls and audit trails.
- Safe backup/restore foundations only where they fit this job; destructive restore requires preview and explicit confirmation.

**Done when:** sensitive actions enforce permissions and hierarchy at execution time, are audited, and cannot silently destroy player data.

**Status:** IMPLEMENTED IN SOURCE (2026-12-21) — `staff`, bans/kicks with hierarchy, `reports`, `appeals`, `claims`, `blocklog` (preview + confirm rollback), audit trail, per-world overrides. Backup/restore deferred to MAJOR-VIII. Maven green; not live-tested.

---

# MAJOR I — Economy and player progression

## MAJOR-I-01 — Full transactional economy and progression

**Outcome:** Cubora provides a connected economy and rewarding progression loop for different server styles.

**Job scope:**
- Economy ledger, configurable currencies, banks, optional interest, vouchers/notes and safe transfers.
- Admin/player shops, selling tools, auction listings/bids, taxes/fees, player trades and offline delivery.
- Jobs/professions, bounties, daily/weekly rewards, streaks, quests, achievements, leaderboards and seasonal reward tracks.
- Optional crates, collectibles, pets/cosmetics, backpacks and graves where they fit the selected vertical slice.
- Every reward source, currency, fee, job and progression feature is separately configurable and auditable.

**Done when:** transfers are transactional/idempotent, duplication/exploit paths are considered, and players can see a useful history of their own economy/progression.

**Status:** IMPLEMENTED IN SOURCE (2026-12-21). Modules `rewards`, `banknotes`, `shop`, `bank`, `auction`, `bounties`, `jobs`, `quests`, `achievements`, `seasons`, `crates` and `backpacks`, plus the shared `/collect` delivery box. Migrations v11 and v12. Maven green (968 tests); not live-tested. Not built: chest player shops (the auction house covers player selling), pets and cosmetics, collectibles and graves. All of these are optional in the job scope.

# MAJOR II — Discord community powerhouse

## MAJOR-II-01 — Complete standalone Discord community and moderation bot

**Outcome:** The embedded bot is useful even when a server owner is primarily managing a Discord community.

**Job scope:**
- Discord slash-command/help experience, permission-safe server setup wizard and previewable server templates.
- Welcome/onboarding, verification, autoroles, role menus, community leveling and profiles.
- Moderation, automod, anti-spam/anti-raid controls, warnings/cases, logs and staff workflows.
- Tickets with forms, assignment, claims, transcripts, retention and ratings.
- Giveaways, polls, suggestions, starboard, events, applications, voice rooms and status boards.
- Per-guild settings, per-module toggles, least-privilege permission guidance and configurable channels/roles.

**Done when:** Discord features can be enabled independently, are permission-safe, recover from interaction failures, and are useful without enabling Minecraft-specific commands.

**Status:** IMPLEMENTED IN SOURCE (2026-12-21). Fourteen Discord modules, each with a plugin-wide switch and a per-server switch (`/modules`): `verify`, `rolemenus`, `profiles`, `cases`, `antiraid`, `logs`, `tickets`, `giveaways`, `suggestions`, `starboard`, `events`, `applications`, `voice` and `statusboard`. They share an interaction router that answers every failed or stale button, a timer thread, typed per-server settings, staff roles and a Discord audit trail. `/modules permissions` lists the least permissions each module needs and what the bot lacks. Migration v13. Maven green (993 tests); not live-tested. Reused from earlier work and not rebuilt: help, the setup wizard with previewable themes, welcome and goodbye, autoroles, leveling, the moderation commands, AutoMod and reaction polls. Polls were not changed: they stay reaction polls without a timer or anonymous mode.

# MAJOR III — One connected Minecraft + Discord ecosystem

## MAJOR-III-01 — Unified player identity and cross-platform services

**Outcome:** A linked player has one consistent identity and permitted actions can move safely between Minecraft and Discord.

**Job scope:**
- Secure link/relink/unlink, one-to-one policy, expiry, rate limits and privacy controls.
- Shared player profile, rank/role mappings, permission mapping and loop-safe bidirectional synchronization.
- Shared moderation cases, appeals, teams, event participation and audit history.
- Configurable Minecraft-to-Discord chat/status/event notifications and player notification preferences.
- Discord surfaces for player lookup, status, balance/history and carefully confirmed economy actions.
- Safe remote controls for announcements, whitelist, maintenance and selected player actions, with explicit permission checks and audit.

**Done when:** every shared action resolves the linked identity, checks permissions in the target system, handles offline/unavailable states and records an audit event.

**Status:** IMPLEMENTED IN SOURCE (2026-12-21). Ten modules, each with a plugin-wide switch: `accounts`, `playercards`, `ranksync`, `modsync`, `mcappeals`, `eventsync`, `notifications`, `mcfeeds`, `discordmoney` and `remote`. All except `eventsync` can also be switched per server with `/modules`. Copying punishments, paying from Discord and staff balance changes ship off. Migration v14. Maven green (1020 tests); not live-tested. Reused from earlier work and not rebuilt: the chat, join, death and server-status bridge (`/bridge`) and the Minecraft status commands. Limits: Discord's own timeout button is not copied to Minecraft (only the bot's `/mute` is).

# MAJOR IV — Any server type, one configurable platform

## MAJOR-IV-01 — Server profiles and mode-specific feature packs

**Outcome:** Owners can start from a preset and combine features for almost any community/server style without separate plugin builds.

**Job scope:**
- Versioned, editable, previewable profiles with clone/export/import/compare and safe re-application.
- Presets: Friends SMP, YouTuber/Creator SMP, Lifesteal, Survival, Hardcore, Creative/Building, Factions, Skyblock, Prison, Minigames, Events, Roleplay and Custom.
- Mode-specific mechanics where necessary: Lifesteal hearts/revive/season rules; Creative plots/trust/reset; Hardcore lives/death/spectator; factions/island/mine progression foundations; roleplay character/local chat; mode-specific world/PvP/economy rules.
- Validate dependencies and conflicts before applying; never silently wipe player data or change permissions without preview.

**Done when:** presets are simply editable configurations over shared systems, and owners can change or combine enabled capabilities afterwards.

**Status:** IMPLEMENTED IN SOURCE (2026-12-21). `/profiles` with thirteen built-in, editable presets, preview, apply, undo, versions, compare, export and import. Eight modules, all off by default: `worldrules`, `hearts`, `hardcore`, `plots`, `islands`, `mines`, `factions` and `roleplay`. Modules can declare conflicts. Migration v15. Maven green (1064 tests); not live-tested. Not built: plot templates and rollback, WorldEdit integration, heart crafting recipes, and minigame arenas (the Minigames and Events presets only combine existing modules until MAJOR-VI-01). Profiles cover Minecraft modules and settings, not Discord ones, permissions or worlds: the plot and island worlds are made once with an admin command.

# MAJOR V — Social systems and community identity

## MAJOR-V-01 — Friends, parties, teams, clans and guilds

**Outcome:** Players can form persistent communities that work across Minecraft and Discord.

**Job scope:**
- Friends, parties, invites, privacy, party chat and shared teleport flows.
- Teams/clans/guilds with roles, membership, homes, optional bank, progression, friendly-fire rules and leaderboards.
- Optional Discord role/private-channel lifecycle for linked groups.
- Member management, transfer of leadership, leave/kick/disband protection, audit and data retention.
- Independent toggles for each social layer and optional integration.

**Done when:** membership and permissions remain consistent, invitations are abuse-resistant, and group data survives disabling the feature.

**Status:** IMPLEMENTED IN SOURCE (2026-12-22). Four modules: `friends`, `parties` and `clans` in Minecraft (all off by default) and `clansync` on Discord, which does nothing until an admin runs `/clan setup`. Migration v16. Maven green (1089 tests). The Minecraft side was played through with test players on Paper 1.20.1 and 1.21.11; the Discord side is not live-tested. "Teams", "clans" and "guilds" are one system, not three. Not built: menus for these commands, parties that survive a restart, and parties on Discord. The bank of a disbanded clan is paid to its leader and does not come back when staff restore the clan.

# MAJOR VI — Events, arenas and replayable gameplay

## MAJOR-VI-01 — Events, minigames and seasonal experiences

**Outcome:** Owners can run repeatable activities that bring Minecraft players and Discord members together.

**Job scope:**
- Event lifecycle, registration, schedules, reminders, objectives, reward delivery and result announcements.
- Arena framework, queues, spectators, match states and complete player-state restoration.
- Duels, Sumo, Spleef, TNT Run, Parkour, Hide-and-Seek and selected lightweight minigames.
- Treasure hunts, community goals, tournaments, world bosses and seasonal events.
- Optional Discord event announcements, participation and results.

**Done when:** players can join/leave safely, matches recover or clean up correctly, rewards are auditable and each event/game type is independently toggleable.

**Status:** IMPLEMENTED IN SOURCE (2026-12-22). `arenas` (seven games, queues, spectators, ready-made arenas) and `gameevents` (tournaments, treasure hunts, community goals, world bosses, seasons) in Minecraft, both off by default, and `eventcast` on Discord, which does nothing until an admin runs `/gameevent setup`. Migration v17. Maven green (1109 tests). Played through with test players on Paper 1.20.1 and 1.21.11, including a crash in the middle of matches; the Discord side is not live-tested. Seasons here are point races between events and matches; the reward track stays in the `seasons` module. Not built: team games, ready-made Parkour and Hide-and-Seek maps, and restoring blocks other than the breakable floors.

# MAJOR VII — Automation and owner customization

## MAJOR-VII-01 — Rule engine, scheduler and no-code customization

**Outcome:** Owners can automate server behavior without writing Java or maintaining external bots.

**Job scope:**
- Trigger/condition/action engine with preview, dry-run, rate limits, permission context and execution history.
- Scheduled/recurring jobs with timezone, pause/resume, retry policy and failure notifications.
- Example automations: join rewards, milestone rewards, rank changes, reports, server-offline alerts and event announcements.
- Custom commands, aliases, messages, menus, reward bundles and reusable templates.
- A friendly GUI/config editor where practical; YAML remains a supported advanced option.

**Done when:** automations can be independently disabled, cannot bypass permissions, avoid infinite loops and expose understandable execution history.

**Status:** IMPLEMENTED IN SOURCE (2026-12-22). `automation` (rules, schedules, history), `customcommands`, `menus` and `bundles` in Minecraft, all off by default, and `autocast` on Discord. Played with test players on Paper 1.20.1 and 1.21.11 and started on 26.3 and 26.4.1; Discord is not live-tested. "Server offline" is reported after a crash, at the next start, because the bot runs inside the server.

# MAJOR VIII — Operations, security and analytics

## MAJOR-VIII-01 — Server health, staff accountability and security controls

**Outcome:** Owners can understand server/community health and respond to problems without intrusive or unsafe automation.

**Job scope:**
- TPS/MSPT, memory, player activity, uptime and bounded trend snapshots; avoid excessive polling.
- Configurable alerts for offline server, performance degradation, unusual moderation volume and community activity changes.
- Backup/restore management, retention, integrity information and explicit restore confirmation.
- Advanced anti-spam/anti-raid, reports, appeals, staff access review, moderation audit and sensitive-action review.
- Privacy controls, data export/deletion/retention, token protection and opt-in metrics with no message-content collection by default.
- Human-reviewed risk signals only; no silent automatic bans or destructive cleanup.

**Done when:** monitoring is configurable and rate-limited, personal data is minimized, and destructive/security-sensitive actions require authorized review.

**Status:** IMPLEMENTED IN SOURCE (2026-12-22). `health`, `backups`, `security`, `joinguard` and `privacy` in Minecraft, all off by default, and `opscast` and `mydata` on Discord, plus two AutoMod rules. Migration v19. Played with test players on Paper 1.20.1 and 1.21.11 and started on 26.3 and 26.4.1; Discord is not live-tested. The bot runs inside the server, so "server offline" is reported while it hangs or at the next start after a crash; an alert while it is off needs a watcher outside it. Worlds are backed up but only unpacked, not swapped in. Minecraft's own player files are not part of a data copy or deletion.

# MAJOR IX — Integrations, developer platform and release readiness

## MAJOR-IX-01 — Compatibility, API, portability and production release

**Outcome:** Cubora can coexist with popular server stacks, support extensions, and be released responsibly.

**Job scope:**
- Optional Vault, PlaceholderAPI, LuckPerms, Geyser/Floodgate, WorldEdit/FAWE and region-plugin adapters.
- Public API/events, stable service contracts, localization and message overrides.
- Data import/export, forward-only migrations, backup/restore guidance and upgrade compatibility.
- Explicit supported Paper/Java/JDA compatibility matrix and packaging metadata.
- Production setup wizard, permission review, security/privacy review, troubleshooting and support docs.
- Release candidate evidence, manual CI, reviewed changelog and owner-approved GitHub release procedure.

**Done when:** integrations are independently toggleable and optional, API compatibility is documented, migrations are safe, and the release can be reproduced and manually approved.

**Status:** IMPLEMENTED IN SOURCE (2026-12-22). Modules `vault`, `placeholders`, `luckperms`, `bedrock`, `worldedit`, `regions`, `language` and `datamove` (off by default) and `api` (on). `/integrations`, `/minecord check`, `/minecord report`, a copy of the database before each upgrade, a byte-for-byte repeatable build, and the documents in `docs/`. No migration. Tried on Paper 1.20.1 and 1.21.11 with test players and on 26.3 and 26.4.1 from the console, with the real Vault, PlaceholderAPI, LuckPerms, WorldEdit, FastAsyncWorldEdit, WorldGuard and EssentialsX on the versions that `COMPATIBILITY.md` lists, and a stand-in for Floodgate. Limits: LuckPerms is only read, Vault's shared banks are not offered, Bedrock players get no native forms, Discord replies stay English, and there is no event for changed balances. Before the first release, the test list in `RELEASING.md` has to be done with a real bot and real players.

## Follow-up: ranks, shops, menus and team games

**Status:** IMPLEMENTED IN SOURCE (2026-12-22). What earlier jobs left out: modules `groups` (permission groups, timed members) and `chestshops`, click menus for friends, parties and clans, and three team games in `arenas`. Migration v20. Played with test players on Paper 1.20.1 and 1.21.11 and started on 26.3 and 26.4.1. Not built: `groups` does not offer itself to other plugins as a Vault permission provider, and prefixes show in chat, not above heads or in the player list.

## Follow-up: hub

**Status:** IMPLEMENTED IN SOURCE (2026-12-23). Module `hub`: a ready-made lobby world, clickable figures for the game modes, and an endless parkour. Migration v21. Played with test players on Paper 1.20.1 and 1.21.11. Not built: figures with a player's skin before Minecraft 1.21.9 (there the look `mannequin` works), money rewards for the parkour.

## Follow-up: worlds

**Status:** IMPLEMENTED IN SOURCE (2026-12-23). Module `worlds`: several game worlds on one server, features switched per world, own items per world, and the hub as lobby. Migration v22. Played with two test players on Paper 1.20.1 and 1.21.11 and started on 26.4.1. Not built: a wallet or home list per world, Lifesteal and hardcore on one server.

## Follow-up: launcher

**Status:** IMPLEMENTED IN SOURCE (2026-12-23). A desktop app in `launcher/` that sets up and runs a server on the owner's computer, and hands out the plugin for hosting providers. Several servers, bringing in an existing one, and a setup from plain vanilla with categories and several worlds were added the same day. Run on Linux with real Paper servers (1.21.11 and 26.3), without players. Also added 2026-12-24: a Plugins page with Modrinth search, a fuller home page and settings, a resource pack from a link, and optional automatic Minecraft updates (tried on Linux only). Also added 2026-12-24: sharing a setup, running one server in turns with friends, and moving a server as one file (tried on Linux with real servers and a plain folder, not with a real cloud drive). A desktop widget with Wallpaper Engine and Lively wallpapers was added on 2026-12-24 (the window tried on Linux, the wallpapers not tried in either program). Signing in with Google is written but waits for an app registration at Google. One address for friends through playit.gg was added on 2026-12-24; tried with playit's real program against a stand-in for its website, not yet with an account. Not built: signed installers, controlling a server at a provider.

## Follow-up: own sounds

**Status:** IMPLEMENTED IN SOURCE (2026-12-24). A Sounds page in the launcher and the module `sounds`, see [SOUNDS.md](SOUNDS.md). No migration. The whole way from a recording to the download was tried on Linux with a stand-in for the microphone and a test player on Paper 1.21.11; the download also on 1.20.1, 1.20.4 and 26.4.1. The installer trial also keeps a recording and downloads the pack on Windows. Not tried with a real Minecraft game, a real microphone, on macOS, or through playit.gg.

## Follow-up: the same settings everywhere

**Status:** IMPLEMENTED IN SOURCE (2026-12-24). The launcher, Minecraft and Discord change the same settings, see [SETTINGS.md](SETTINGS.md). Module `discordsettings` for `/settings` on Discord. No migration. Tried on Paper 1.20.4 with a test player and a stand-in for Discord, and in the launcher on Linux. Not tried on real Discord.

---

## Explicit non-goals unless the owner adds them

Do not silently expand into a full anticheat engine, anti-xray engine, WorldEdit replacement, proxy/network orchestration, hosting control panel, mandatory hosted backend, paid Cubora tier, or invasive telemetry. Integrate with specialist tools where appropriate.

## When a job is done

A job is done when its user-visible features work end to end, are permission-checked, can be switched on and off, are discoverable in game, and are listed in `FEATURE_CATALOG.md` and `CHANGELOG.md`. A green build does not prove live Paper or Discord behaviour.
