# MineCord owner guide

This guide keeps development fast and gives the owner final control over builds, GitHub changes and releases.

## 1. Start a Claude Code session

Open the repository root in Claude Code and send:

```text
continue
```

Claude should read `docs/NEXT.md`, the one active job in `docs/ROADMAP.md`, and only the relevant code references. It should not run a repository-wide audit or start another job.

To focus the current job, say for example:

```text
For the current job, prioritize the player-facing part. Keep the scope inside the active job and preserve remaining checklist items.
```

To switch usage mode:

```text
MODE: PRO
```

or

```text
MODE: FREE
```

Pro is one active job per 5-hour rolling window. Free is one small subtask per window. Both modes must stop before the available usage limit.

## 2. Run Maven whenever you want

Claude never runs Maven, compilers or tests. You can run this whenever you decide:

```bash
cd plugin && mvn -B -q verify
```

You do not need to build after every edit or every job. Choose checkpoints that make sense to you: after a meaningful change, before a release candidate, or when investigating a reported issue.

Tell Claude the result:

- `BUILD GREEN` — Claude records your owner-reported result and does not rebuild.
- `BUILD FAILED` plus the output — Claude fixes the reported problem and stops. It does not rerun Maven.
- `BUILD NOT RUN` — no build evidence is added.

A local Maven result is separate from GitHub Actions and from live testing on a Paper server/Discord.

## 3. The 12-job plan

The roadmap is organized into 12 meaningful product jobs, grouped as Beta and Major releases. It is not a claim that the entire long-term platform is guaranteed to fit into exactly 12 usage windows. The aim is to remove overhead and deliver substantial vertical slices, not to promise impossible scope.

Claude should work on one job only per Pro window. If a job needs more than one safe window, it remains the active job; Claude should not fragment the roadmap into micro-tasks or claim unfinished scope complete.

## 4. Connect GitHub MCP

When you connect GitHub MCP in Claude Code, confirm it is connected to the correct MineCord repository and grant only the write permissions needed for normal repository updates.

The repository instructions authorize Claude, once MCP is available, to:

- create/update a dedicated `claude/<job-id>-<short-description>` branch;
- commit only the active job's changes;
- push that feature branch;
- create or update a **DRAFT PR** to the default branch.

Claude must never push directly to the default branch, merge a PR, force-push, delete branches, change repository settings/secrets, dispatch workflows or publish anything under this standing permission.

Recommended GitHub repository settings:

- Protect the default branch; require pull requests.
- Disable force pushes and branch deletion on the default branch.
- Require owner review before merging.
- Require CI checks before merge only if/when you decide to enable CI.
- Keep release creation restricted to trusted maintainers.

## 5. Release safely

Normal development does not create tags or releases. The repository no longer uses an automatic tag-push release trigger.

Before a release, review the PRs and merged commit, inspect the exact changes, back up server data, check config/database migration notes, and decide on the version. Then explicitly tell Claude:

```text
RELEASE APPROVED: v1.2.3
```

This approval authorizes preparation of that named release only. The actual GitHub release is a separate manual workflow requiring confirmation and a successful release-time build. Never release a draft PR, an unbuilt JAR or a commit with unresolved critical issues.

## 6. Server profiles and toggles

The target presets include Friends SMP, YouTuber/Creator SMP, Lifesteal, Survival, Hardcore, Creative/Building, Factions, Skyblock, Prison, Minigames, Events, Roleplay and Custom.

Presets are editable bundles. Turn on only the modules you need. Each meaningful module/subfeature, command, event, notification destination, automation and integration should have its own switch where independent control is useful. Disabling a feature should stop its behavior, not erase its data.

## 7. Useful owner phrases

| Phrase | Meaning |
|---|---|
| `continue` | Continue only the active job. |
| `MODE: PRO` | Use Pro-sized scope, one active job per rolling window. |
| `MODE: FREE` | Use one small subtask only. |
| `BUILD GREEN` | Record owner-reported Maven success. |
| `BUILD FAILED` + output | Fix only the supplied failure; stop afterwards. |
| `BUILD NOT RUN` | Do not change build evidence. |
| `GITHUB SYNC: OFF` | Leave changes local; do not use GitHub MCP writes. |
| `GITHUB SYNC: ON` | Use the already-authorized feature-branch + draft-PR process if MCP is connected. |
| `RELEASE APPROVED: vX.Y.Z` | Begin release preparation for exactly that version; no implicit approval for other versions. |

## 8. What Claude must never do by default

- Run Maven, tests or compilers.
- Start a second roadmap job in the same window.
- Re-audit the entire repository or re-test all old features.
- Automatically poll, schedule or repeatedly check the repository.
- Push to the default branch, merge, force-push or delete owner branches.
- Create tags, publish releases/packages, deploy or dispatch GitHub Actions.
- Commit secrets, tokens, private databases, player data or generated build artifacts.
