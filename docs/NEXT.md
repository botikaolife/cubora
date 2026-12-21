# Current MineCord job

MODE: PRO
PLAN: Claude Pro
ACTIVE_JOB: BETA-01
BUILD: OWNER-CONTROLLED
GITHUB: FEATURE-BRANCH-AND-DRAFT-PR-WHEN-MCP-CONNECTED

`NEXT.md` is the single source of truth for the active job. Read this file, then the one matching job in `ROADMAP.md`, then only directly relevant code-map/design references.

## Active job: BETA-01 — Core platform, module toggles and setup foundation

**Goal:** make the existing module/settings foundation consistent and reliable. Reuse the current implementation; do not start a broad rewrite.

**First implementation pass:** inspect only the current module registry, settings service, module manager, setup UI and the lifecycle wiring they directly use. Identify the smallest high-value missing piece in the toggle contract and implement that end-to-end. Avoid re-auditing every feature.

**Progress (2026-12-21, slice 1 — Maven GREEN, 918 tests, see BUILD_LOG.md; not live-tested):**
- Added `settings/CommandOwners` (pure, tested) and `game/CommandGate` (Bukkit). Every Minecraft module command in `GameplayModule` is now bound with its owning module ID. While the module is not RUNNING the command is refused with one consistent message, tab completion is empty, and it is removed from players' command lists via `PlayerCommandSendEvent`; `player.updateCommands()` runs when any module changes state.
- `ModuleManager.onStateChange(...)` notifies real state transitions; a throwing listener is logged and ignored.
- Tests added (passing): `CommandOwnersTest`, `ModuleManagerTest.stateListenersHearRealChangesOnlyAndCannotBreakTheManager`.
- Confirmed during inspection: `GameConfig.*Enabled()` already reads `SettingsService`, so module enabled state has one source of truth on the Minecraft side.

**Resume point (next slice of BETA-01):** module dependency/conflict declarations with validation messages in `ModuleManager.setEnabled` and setup preview (no current module hard-requires another — Trading/Kits/RTP degrade without Economy — so start with a soft "works better with" note plus the hard-dependency mechanism); then Discord-side handler gating for leveling/automod/bridge; then a `/settings` overview line listing each module's commands via `CommandOwners.commandsOf`. The per-executor "turned off" checks are now redundant but harmless; leave them unless touching those files.

**Acceptance checklist:**
- [x] One clear source of truth for module/subfeature enabled state. (Minecraft side; Discord side not re-checked)
- [ ] Disabled modules register no outward commands/listeners/tasks/Discord handlers. (Minecraft commands + listeners done in source; Discord handlers remaining)
- [ ] Disabling retains data; re-enabling does not require recreating it.
- [ ] Dependencies/conflicts produce clear validation messages.
- [ ] Settings/setup surfaces make toggles discoverable and safe.
- [ ] Focused tests are added in source for risky toggle/lifecycle rules where useful (do not execute them).
- [ ] Docs reflect actual implemented behavior, not planned behavior.

**Scope guard:** do not redesign every GUI, rewrite the database layer, introduce a new backend, or implement another roadmap job here. If the full checklist exceeds the safe window, finish one coherent vertical slice and preserve the remaining checklist under BETA-01.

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
