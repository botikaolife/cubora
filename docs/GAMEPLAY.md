# Gameplay systems and server modes

Gameplay systems are reusable modules. A server mode is a preset that selects modules, permissions, world rules, rewards and Discord setup. Avoid implementing separate forks for Friends SMP, Lifesteal, Creative or Creator SMP.

## Common platform systems

The following modules should be composable across modes:

- Player utilities, homes, warps, spawn, teleport requests and player profiles.
- Economy, shops, auctions, banks, jobs, bounties and transaction history.
- Ranks, groups, permissions, kits and progression.
- Chat channels, filters, social tools, friends, parties and teams.
- Claims, region flags, block history and rollback.
- Moderation, reports, staff tools and audit history.
- Quests, achievements, rewards, crates, cosmetics and leaderboards.
- Events, minigames, arenas and scheduled activities.
- Discord linking, roles, channels, announcements and player notifications.

Each module and meaningful subfeature is independently configurable. A profile enables a recommended combination; owners may alter it at any time.

## Mode profiles

| Profile | Suggested module combination |
|---|---|
| Friends SMP | Private onboarding, whitelist requests, homes/teleports, lightweight economy, optional claims, chat, backups and private Discord channels |
| Survival SMP | Homes/warps, economy, shops, claims, ranks, kits, quests, events, moderation, chat and status boards |
| YouTuber/Creator SMP | Creator/staff groups, whitelist, privacy controls, event scheduler, server announcements, moderation tools, optional audience events and dedicated Discord spaces |
| Lifesteal | PvP, heart system, steal/revive rules, combat handling, statistics, leaderboards, season rules and Discord announcements |
| Hardcore | Lives/death policy, spectator or ban behavior, reset/season archive, team policy, world rules and staff recovery controls |
| Creative/Building | Creative world, plots, trust/visitor permissions, templates, plot reset/rollback, chat and optional WorldEdit integration |
| Factions-lite | Factions, claims, power, ally/enemy relations, faction chat, PvP rules, optional raids and economy |
| Skyblock-lite | Island creation, island protection, teams, upgrades, challenges, economy and leaderboards |
| Prison-lite | Mines, rank-up ladder, prestige, shops, sell areas, quests and per-world controls |
| Minigames | Arena framework, queues, spectators, inventory restore, rewards, stats and game-specific toggles |
| Roleplay | Character profiles, jobs, local chat, emotes, groups, events and optional currency |
| Custom | Any combination of modules and per-world/per-channel settings |

These are built in as `/profiles`. Lifesteal, Hardcore, Creative, Factions, Skyblock, Prison and Roleplay have their own modules (see MAJOR-IV-01 in the roadmap). The table is the design target: arenas for Minigames, and plot templates, rollback and WorldEdit for Creative, are not built yet.

## Lifesteal design notes

The heart module must define configurable starting hearts, minimum/maximum hearts, steal amount, cooldown, revival, crafting/earning rules, offline death behavior, combat tagging and staff recovery. Policies such as banning or spectating at zero hearts must be separate switches. Provide protections against alt abuse, self-farming and repeated targeting. Do not hard-code one Lifesteal ruleset.

## Creative / building design notes

Plot ownership and permissions should be distinct from the global claim system but reuse shared trust and audit services where possible. Owners need plot create/assign/reset, trusted builders, visitor permissions, configurable plot sizes, templates and optional rollback. WorldEdit/FAWE remains an optional integration rather than an assumed dependency.

## YouTuber / Creator SMP design notes

The profile should provide creator/staff groups, private access/whitelist workflows, event scheduling, announcement templates, privacy/stream-friendly controls and optional audience-interaction hooks. Do not create invasive player tracking or expose private player data for stream overlays by default. Every audience-triggered action must be configurable, rate-limited and permission-safe.

## Minigame safety

Minigames that alter player state must save a complete snapshot before the match: location, inventory, armor/offhand, health, food, effects, experience, gamemode, flight state and other changed attributes. Restore on win/loss, quit, plugin disable and restart recovery. Do not launch a minigame packet without a clear crash/restore story.

## Profile apply behavior

1. Show exactly which modules/settings/worlds/Discord resources will change.
2. Validate dependencies and conflicts.
3. Preserve player data and existing user-created resources.
4. Ask for confirmation before destructive resets.
5. Report applied, skipped and failed operations.
6. Allow individual toggles to diverge from the original profile after apply.
