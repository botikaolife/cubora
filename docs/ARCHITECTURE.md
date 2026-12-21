# Architecture

## Current runtime (source-backed)

- Active product: `plugin/` Maven project.
- Platform: Paper 1.20.1 and newer. The build uses the 1.20.1 API and Java 17 on purpose, so the compiler rejects calls the oldest version lacks. Calls that differ on newer versions go through `compat/ServerCompat`.
- Discord: JDA 5 embedded in the plugin.
- Storage: SQLite bundled with the plugin.
- Main package: `com.mcserver.discordbot`.
- Default artifact: `plugin/target/minecord.jar`.
- `backend/` and `supabase/` are parked experiments, not runtime dependencies.

The embedded bot starts and stops with the Minecraft server process. If Paper is offline, the embedded Discord bot is offline too. Do not imply it is a separate always-on hosted bot.

## Target architecture

MineCord should stay modular internally while presenting one coherent product:

1. **Runtime adapters** — Paper commands/events/schedulers and JDA slash commands/buttons/select menus/modals.
2. **Application services** — use cases such as transfer money, grant rank, create claim, open ticket, record punishment, send announcement.
3. **Shared domain services** — identity/linking, permissions, economy, ranks, teams, moderation cases, events, notifications and audit history.
4. **Feature modules** — independently enabled user-facing capabilities. Each module declares its ID, defaults, dependencies, commands, listeners, tasks and Discord handlers.
5. **Persistence** — repositories/stores over SQLite, forward-only migrations, explicit transactions for money/items/inventories and durable state that must survive restart.
6. **Presentation** — Minecraft command/GUI/message layer and Discord command/component/embed layer.

This is the target organization, not a claim that every service already exists. Add architecture only when an active roadmap job needs it. Prefer reusing existing code over introducing a framework for its own sake.

## Module lifecycle contract

Each user-facing module declares:

- Stable ID and display name.
- Independent enabled setting and safe default.
- Optional subfeature switches.
- Declared module dependencies, including what happens if a dependency is disabled.
- Permission nodes for every protected action.
- Config keys with validation and documented defaults.
- Minecraft commands/listeners/tasks and/or Discord handlers it owns.
- Data it reads/writes and migration needs.

When disabled, a module registers no commands, listeners, scheduled tasks, Discord handlers or outgoing behavior. It must not delete its data. It must be safe to enable/disable at runtime only where the current lifecycle supports it; otherwise make the change apply on restart and say so clearly.

Shared infrastructure can remain running when any enabled feature depends on it. It must not accidentally activate disabled module behavior. Dependency cycles are forbidden. The settings UI should show why a module cannot start when a required dependency is unavailable.

## Profiles and presets

A profile is a versioned set of module and subfeature settings, permissions, worlds, messages and Discord setup defaults. It is not a separate code path. Applying a profile must:

1. Preview the changes.
2. Validate dependencies and unavailable optional integrations.
3. Preserve existing player and module data.
4. Apply only configuration/settings changes requested by the profile.
5. Report what changed and what could not be applied.
6. Remain editable after application.

## Threading and runtime safety

- Never block the Bukkit/Paper main thread on disk or network I/O.
- Never call Bukkit APIs directly from a JDA callback thread; schedule onto the correct Paper thread.
- Keep Discord REST work asynchronous and rate-limit aware.
- Do not use global static mutable state for per-guild/per-player data.
- Guard tasks/listeners with their module lifecycle and cancel them on disable.
- Handle player offline, Discord unavailable, database failures, shutdown and restart paths explicitly.

## Data and migration rules

- SQLite is the default local store. Keep schema migrations forward-only; never edit a migration that could have shipped.
- Use transactions for balances, trades, player-shop/auction escrow, inventory snapshots, claim ownership changes and other multi-row state transitions.
- Never lose money/items on partial failures. Use explicit idempotency keys or transaction state when retries are possible.
- Back up before destructive owner actions. Disabling a module does not drop tables or rows.
- Store only data needed for a feature. Provide retention/cleanup settings for logs, tickets, transcripts and audit events.

## Permissions and audit

Permissions must be checked at the point of action, not merely when opening a GUI or displaying a Discord button. Re-check permission and target hierarchy on every click, modal submit and asynchronous completion. Cross-platform actions must resolve a linked account and check the actor's effective permission. Record sensitive actions with actor, target, action, result and timestamp; do not log secrets.

## Optional integrations

Vault, PlaceholderAPI, LuckPerms, Geyser/Floodgate, WorldEdit/FAWE and region tools are optional adapters. MineCord core must remain useful without them. An integration being present must not silently change behavior; its module must be visible and toggleable.

## Performance principles

- Avoid per-tick scans when events, caches or bounded refresh intervals are sufficient.
- Give status boards and dashboards configurable refresh intervals with sensible defaults.
- Batch database reads/writes where appropriate and cache only with clear invalidation.
- Do not add a background poller without a player/owner-visible requirement.
- No continuous full-table or whole-world scans for simple status display.
- Profile actual bottlenecks before optimizing unrelated code.

## Packaging and CI

Avoid automatic polling, scheduled builds and repeated test loops. No build is run by Claude Code.

The owner controls local Maven runs. Claude Code does not execute Maven or tests automatically. GitHub Actions are manual-only by default. The owner may dispatch `.github/workflows/ci.yml` when a remote checkpoint is wanted; Claude must not dispatch it without explicit instruction. The release workflow is also manual and confirmation-gated. A local owner-reported Maven success, a GitHub CI result and live-server verification are separate evidence levels.
