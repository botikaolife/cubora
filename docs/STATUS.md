# MineCord project status

## Product direction

MineCord is being developed as an all-in-one Minecraft server platform and Discord bot. The product roadmap is organized into 12 meaningful jobs in `ROADMAP.md`. The target is a configurable ecosystem for different server types, with editable presets and independently toggleable modules/subfeatures.

## Current implementation snapshot

The supplied repository contains foundations for:

- Paper plugin startup, configuration, module/settings infrastructure and SQLite migrations.
- Minecraft homes/warps/spawn/teleports, economy, trading, kits, rank limits, moderation, profiles/stats, activity logging, announcements and spawn protection.
- Embedded JDA bot commands, moderation/community utilities, account linking, chat bridge, setup/server builder, tickets, welcome and automod components.

These are source-level observations, not proof that every feature compiles or works live. Use `FEATURE_AUDIT.md`, `FEATURE_CATALOG.md` and `CODE_MAP.md` for relevant implementation references only when needed; do not repeat broad audits during normal sessions.

## Runtime constraints

- The current default architecture is a Paper plugin with an embedded Discord bot. The bot is online only while the Minecraft Paper process is running.
- Current target details are in `plugin/pom.xml` and plugin metadata; do not assume compatibility beyond the declared target.
- `backend/` and `supabase/` are parked experiments, not part of the default installation.

## Build and verification

- Canonical owner command: `cd plugin && mvn -B -q verify`.
- The owner alone runs Maven and tests, whenever desired. Claude Code never runs them.
- Latest Maven result: green on 2026-12-21 (run by Claude at the owner's request; see `BUILD_LOG.md`).
- GitHub Actions are manual-only by default; Claude does not dispatch them.
- Maven green, CI green and live Paper/Discord verification are separate evidence levels.

## Current next job

BETA (BETA-01, BETA-02, BETA-03) is implemented in source as of 2026-12-21: Maven green (945 tests), **not live-tested**. It adds module dependencies, 11 new Minecraft modules (24 in total), bans and kicks, an audit trail and migration v10. Next job: `MAJOR-I-01`, after the owner live-tests BETA (checklist in `NEXT.md`).

## GitHub update and release policy

Once GitHub MCP is connected, Claude may create/update a scoped feature branch, push that branch and open/update a DRAFT PR. It may not push to the default branch or merge. Tags, releases, packages, deployments and workflow dispatches require separate explicit owner approval. The release workflow is manual and confirmation-gated; pushing a tag does not publish a release.
