# Current MineCord job

MODE: PRO
PLAN: Claude Pro
ACTIVE_JOB: MAJOR-I-01
BUILD: OWNER-CONTROLLED
GITHUB: FEATURE-BRANCH-AND-DRAFT-PR-WHEN-MCP-CONNECTED

`NEXT.md` is the single source of truth for the active job. Read this file, then the one matching job in `ROADMAP.md`, then only directly relevant code-map/design references.

## Active job: MAJOR-I-01 — Full transactional economy and progression (not started)

Read the MAJOR-I-01 row in `ROADMAP.md` before starting. **Before starting it, live-test BETA on a Paper server** (see the checklist below); BETA is Maven green but has never run on a real server.

## BETA — completed in source (2026-12-21)

All three BETA jobs were implemented in one session at the owner's request ("do everything in beta"). Maven verify is green (945 tests, see `BUILD_LOG.md`). **Nothing below has been live-tested on Paper or Discord.**

**BETA-01 (core platform):**
- [x] One source of truth for module state (`SettingsService`; Minecraft and Discord handlers read `ModuleManager`).
- [x] Disabled modules register no commands/listeners/tasks/Discord handlers (Minecraft command gate; every new module is a listener/task lifecycle; Discord leveling/automod/bridge were already gated by `isRunning`).
- [x] Disabling keeps data; no lifecycle deletes rows.
- [x] Dependencies: `ModuleRegistry.requires/suggests`; `ModuleManager` refuses enabling without a requirement and disabling something a running module needs, with exact `/settings` hints; start/reconcile leave a blocked module FAILED with a reason. `appeals` requires `moderation`; trade/kits/rtp suggest economy; reports suggests moderation.
- [x] `/settings list` and the settings menu show "Not running: why", needs, works-better-with, needed-by and each module's commands.
- [x] `/setup` review shows all modules (6-row menu), warns about dependency problems, and applies switch-offs before switch-ons. New preset `protected`.
- [x] Per-world overrides: `gameplay.worlds.<world>.disabled-modules` refuses a module's commands in that world.
- [x] Focused tests: `ModuleDependencyTest`, updated `MinecraftSetupTest`/`ModuleCatalogTest`.

**BETA-02 (everyday Minecraft):** new modules `adminutils` (15 commands, each with its own switch and `.others` permission), `social` (msg/reply/ignore/nick/socialspy/msgtoggle, sub-switches), `mail`, `chat` (format with rank, colours, local channel; off by default), `chatfilter` (words/caps/links/spam, each switchable; off by default), `visuals` (MOTD, tab header/footer; off by default); teleport `blocked-worlds`. Tests: `BetaRulesTest`, `BetaStoresTest`.

**BETA-03 (administration):** `staff` (vanish, staff chat, maintenance, restart countdown, whitelist requests), moderation gained `/kick /ban /tempban /unban /modhistory` with staff-level hierarchy (`minecord.staff.level.<n>`) and ban enforcement at pre-login, `reports`, `appeals` (needs moderation), `claims` (chunk claims, trust, flags; off by default), `blocklog` (history, inspector, lookup, rollback **preview + confirm**, retention; off by default), shared audit trail (`/audit`, table `mc_audit`). Migration v10 adds 12 tables.

**Known limits (carry into later jobs, do not claim otherwise):** no permission groups/timed ranks/sidebar/nametags (MAJOR-IV/VII); friends/parties are MAJOR-V; claims are whole chunks with per-owner flags and protect containers but not doors/buttons/entities; block history logs breaks, places and container *opens* (not item moves, explosions or entities); per-world overrides apply to commands, not listeners; backups/restore deferred to MAJOR-VIII; Discord side unchanged in BETA-02/03.

**Live-test checklist (owner):** toggle each new module with `/settings` and confirm its commands disappear; try enabling `appeals` with moderation off; `/ban` + rejoin; `/vanish` with a second account; `/maintenance on`; `/claim` + break as another player; `/blocklog rollback` preview then `/blocklog confirm`; `/setup` review page layout.

## Owner-controlled build protocol

The owner may run Maven whenever they choose:

```bash
cd plugin && mvn -B -q verify
```

Claude Code must never run Maven, compilers or tests. The owner can report:

- `BUILD GREEN` — record the owner-reported green result and date; do not rebuild.
- `BUILD FAILED` plus output — fix only the relevant reported failures and stop; do not rerun.
- `BUILD NOT RUN` — leave build evidence unchanged.

## Usage modes

- `MODE: PRO` — one active job per 5-hour rolling window. Aim to use no more than roughly 70–75% of currently available usage, leaving reserve. Do not chain the next job. If it is too large, deliver a bounded complete slice and resume this same job in a later window.
- `MODE: FREE` — one small subtask from the active job per 5-hour rolling window. Do not attempt the full Pro scope.
- If a usage warning appears or remaining usage is low, stop at a safe file boundary and update this file with the exact resume point.

## GitHub MCP update protocol

Once the owner connects GitHub MCP and the target repository is confirmed, the owner has authorized Claude to update the repository using a dedicated `claude/<job-id>-<short-description>` branch, scoped commits, push to that branch and a DRAFT PR. Never push to the default branch or merge. This permission does not include tags, GitHub Releases, packages, deployments or workflow dispatches.

If MCP is not connected or cannot perform the operation, keep safe local changes and explain what remains for the owner.

## Release safety

No tag-triggered releases. Claude never creates/pushes release tags or publishes releases. A separate exact owner approval such as `RELEASE APPROVED: v1.2.3` is required for release preparation; the owner creates/pushes the tag and manually dispatches the confirmation-gated workflow.

## After the active job

Update this file to the next job only when the current job's documented acceptance criteria are complete. If partial, keep `ACTIVE_JOB: BETA-01` and note the exact remaining work. Never claim built/live-verified without owner evidence.
