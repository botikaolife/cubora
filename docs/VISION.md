# MineCord vision

## Product statement

**MineCord is the all-in-one Minecraft server platform and Discord bot.** One configurable ecosystem for gameplay, player experience, server operations and community management. Owners choose a server profile, enable only the modules they want, and manage connected features from Minecraft and Discord.

The ambition is to make owners ask “Can MineCord do this?” before installing another general-purpose plugin or bot. It must deliver real, maintainable features—not a huge list of placeholder commands.

## One platform, two experiences

### Minecraft

Player utilities, social/chat, economy, shops/auctions, ranks/permissions, claims/protection, moderation, rewards/progression, teams, game modes, minigames, visuals and server operations.

### Discord

Moderation, automod, onboarding, verification, tickets, logs, role tools, giveaways, polls, suggestions, events, applications, voice utilities, status boards and permitted Minecraft controls.

### Shared services

Linked identity, permissions, ranks, economy, player profiles, teams, moderation cases, events, automation, notifications, audit history, scheduler and data retention.

## Server types are presets, not code forks

Support editable starting presets for Friends SMP, YouTuber/Creator SMP, Lifesteal, Survival, Hardcore, Creative/Building, Factions, Skyblock, Prison, Minigames, Events, Roleplay and Custom. A preset enables a set of independently configurable modules and sensible defaults; it never locks the owner into one mode or silently deletes data. Any mix of features should be allowed when dependencies are satisfied.

## Toggle-first by design

Every user-facing module is independently toggleable. Meaningful subfeatures, commands, event types, Discord handlers, notification destinations and integrations have child toggles where useful. Disabled features register no outward behavior and retain stored data. Enabling/disabling must be safe and understandable.

## Owner-friendly operation

- Default installation remains one Paper plugin JAR with an embedded Discord bot.
- Setup and presets should make common configurations possible without editing Java.
- Commands provide speed; Minecraft GUIs and Discord buttons/menus provide discoverability.
- No required hosted backend for core use.
- Keep permissions, configuration and audit history clear.
- Use safe defaults, bounded work and explicit confirmations for destructive actions.

## Developer-friendly operation

- Preserve existing source and make additive changes.
- Use shared services rather than duplicating business logic.
- Keep persistence transactional where money/player state is involved.
- Do not block Paper's main thread with database/network I/O or call Bukkit APIs directly from JDA threads.
- Use forward-only migrations and support portable local data.
- Keep optional integrations decoupled.

## Usage-efficient development

The roadmap has 12 meaningful jobs. Claude works on one active job per Pro 5-hour rolling window, preserving usage for correction and handoff. Free usage is limited to one small subtask per rolling window. The owner runs Maven whenever they choose. Claude never performs local builds or tests. GitHub MCP updates use feature branches and draft PRs; merges and releases remain owner-controlled.

## Scope boundaries

MineCord should cover common needs comprehensively, but must not pretend to be a full anticheat, WorldEdit replacement, proxy/network orchestrator or hosting panel. Integrate specialist products where appropriate. Avoid collecting player message content by default and keep telemetry opt-in.
