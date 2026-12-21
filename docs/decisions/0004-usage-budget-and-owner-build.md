# ADR 0004: 12-job roadmap, usage guard and owner-controlled builds

**Status:** accepted

## Context

The previous roadmap split work into too many tiny packets. Repository exploration, automatic Maven runs, repeated full-suite tests, chained tasks and excessive documentation updates consumed usage without proportional player-visible progress. The owner wants substantial jobs, control over when Maven runs and conservative Claude usage.

## Decision

1. The roadmap is organized into 12 meaningful jobs, grouped as Beta and Major release bands.
2. `docs/NEXT.md` identifies exactly one active job. Claude Pro works on one active job per 5-hour rolling window, targeting no more than roughly 70–75% of currently available usage. Claude Free performs one small subtask from the active job per rolling window.
3. Usage accounting varies. The target is a conservative scope rule, not a promise that the entire platform will be completed in exactly 12 windows. If a job is too large, deliver a useful complete slice and resume the same job later; do not create micro-packet sprawl.
4. Claude Code never invokes Maven, compilers or tests. The owner may run `cd plugin && mvn -B -q verify` whenever they choose.
5. `BUILD GREEN` is an owner-reported result; record it without rebuilding. `BUILD FAILED` output is fixed; then stop and wait for the owner.
6. No repeated old-feature audits, constant polling, scheduled verification loops or full-suite testing after every edit. Add focused tests for risky logic; execution is owner-controlled.
7. GitHub Actions are manual-only by default. Claude does not dispatch them without explicit owner instruction.
8. Normal sessions read `NEXT.md`, the active job and only directly relevant code/design references.

## Consequences

Visible progress is prioritized over task count. Some large roadmap jobs may take more than one rolling window; they remain one product job and are not falsely marked complete. Local Maven, GitHub Actions and live server verification are separate evidence levels.
