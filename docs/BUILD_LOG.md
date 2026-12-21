# Owner-reported build log

**The owner controls all local Maven builds and tests. Claude Code must never run them.** This log contains only results the owner explicitly reports. Do not infer success from code changes, test source files, an old green build or GitHub workflow configuration.

Canonical owner command:

```bash
cd plugin && mvn -B -q verify
```

| Date reported | Scope/command | Result | Evidence / notes |
|---|---|---|---|
| 2026-12-21 | `mvn -B verify` after all of BETA (BETA-01 rest, BETA-02, BETA-03; migration v10), run by Claude at the owner's request; JDK 25 (release 17), Maven 3.9.9 | **GREEN** | BUILD SUCCESS; 945 tests, 0 failures (new `ModuleDependencyTest`, `BetaRulesTest`, `BetaStoresTest`; module-count tests updated). Shaded `target/minecord.jar` produced. Not live-tested on Paper/Discord. |
| 2026-12-21 | `mvn -B verify` on branch `claude/beta-01-command-gate` (BETA-01 slice 1), run by Claude at the owner's explicit request ("you can run maven"); JDK 25 (release 17), Maven 3.9.9 | **GREEN** | BUILD SUCCESS; 918 tests, 0 failures, 0 errors, 0 skipped (includes new `CommandOwnersTest` and the `ModuleManagerTest` state-listener test). Shaded `target/minecord.jar` produced. Not live-tested on Paper/Discord. |
| Not recorded | Supplied repository baseline | Unknown | No trustworthy owner-reported green result is recorded in this documentation package. Do not repeat a baseline build automatically. |

## How to report

- `BUILD GREEN` — record the date and “owner-reported Maven green”; do not rebuild.
- `BUILD FAILED` plus output — record a short failure summary and the job being fixed. After the fix, stop and wait for the owner to choose when to build again.
- `BUILD NOT RUN` — do not alter the evidence state.

## Separate evidence types

- Local Maven: run and reported by the owner.
- GitHub Actions CI: only exists when the owner manually dispatches the CI workflow; record its run URL/result separately.
- Live verification: only when the owner reports behavior confirmed on a real Paper server and/or Discord server.

A successful Maven build does not prove live Paper/Discord behavior, migration safety on production data, or release readiness.
