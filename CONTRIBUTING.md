# Contributing to MineCord

Thanks for helping build an open-source Minecraft server platform and Discord bot. The active runtime is `plugin/`; the product plan and module contract live in `docs/`.

## Before changing code

- Read `docs/NEXT.md` and the matching job in `docs/ROADMAP.md` for planned work.
- Keep changes inside one coherent feature, fix or job slice.
- Preserve owner work and existing data. Do not do broad refactors without a concrete requirement.
- Do not claim a roadmap capability is implemented until its user-visible path is complete.
- Make user-facing modules and meaningful subfeatures independently toggleable.

## Build and tests

The canonical local plugin check is:

```bash
cd plugin && mvn -B -q verify
```

For the project-owner Claude Code workflow, **the owner alone runs Maven and tests** whenever they choose. Claude Code must not run them. The owner may report `BUILD GREEN` or paste `BUILD FAILED` output; the result is recorded in `docs/BUILD_LOG.md` without a rebuild.

GitHub Actions are manual-only by default. Do not dispatch CI or release workflows without explicit owner instruction. A GitHub Actions result and a local owner-reported Maven result are separate evidence.

## Code and safety rules

- Follow the versions declared in the active Maven project.
- Respect Paper/Bukkit main-thread requirements and JDA thread boundaries.
- Disabled modules must not register commands, listeners, tasks, Discord handlers or outward behavior; disabling must not delete data.
- Reuse shared services for identity, permissions, economy, notifications, event delivery and audit history.
- Add database migrations forward-only; never edit a migration that may have shipped.
- Use transactions for balances, escrow, inventory state and other coupled data changes.
- Check permissions when the action executes, including GUI callbacks and Discord interactions.
- Never commit tokens, credentials, local databases, `.env` files or private player data.
- Add focused tests for meaningful rules and risky state transitions; do not add expensive redundant test cycles.

## GitHub branches and pull requests

- Work on a dedicated feature branch; never develop directly on the default branch.
- Keep commits scoped to the feature/job and preserve unrelated changes.
- Use draft PRs for work that is not yet approved for merge.
- PR descriptions must state user-visible behavior, affected modules/toggles, config/database migration impact, permission changes, risks, and the verification actually performed.
- Never merge, force-push, delete owner branches or change repository settings without maintainer approval.
- Never publish a release, package, tag or deployment without explicit version-specific approval.

## Scope

Do not add a required hosted backend or dashboard as an incidental dependency. `backend/` and `supabase/` are parked. Optional compatibility adapters must not be required for core MineCord behavior.
