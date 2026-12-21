# Status

_Last updated: docs overhaul after session 12B. Read this, then `NEXT.md`._

## Where we are

Rows 0 to 12 are built: shared settings, GUI framework, `/setup` wizards (Minecraft and Discord), homes/warps/spawn/TPA/RTP, economy and safe trading, kits, rank limits, moderation, activity log, announcements, spawn protection, 70 Discord commands, themes and builder with live-safety, rules/tickets/support, welcome/automod/moderation, and the chat bridge with per-event switches and start/stop notices. About 27k lines of Java, 911 tests.

Detailed per-feature evidence: `FEATURE_AUDIT.md`. Full history: `archive/STATUS_THROUGH_12B.md` (do not read in a session).

## Honest limits

- The owner builds with Maven locally and reports it works for earlier phases; builds for rows 6B3 to 12B are **not recorded** in `BUILD_LOG.md` yet. Treat them as `Implemented (untested)` until the owner records a green `mvn -B verify`.
- No feature has a recorded **live** run for rows 7 to 12 (bridge, builder, community, moderation).
- Many JDA and Paper calls from rows 7 to 12 were written from memory (see the archived status for the list).

## What changed in the docs overhaul

- New vision, design systems for Minecraft and Discord, a feature catalog with ~120 toggleable features, and a new roadmap (tracks V, D, E, R, M, H, S, L) with every row pre-sized for one 5-hour window.
- Repo cleanup: stray `javac.*.args` and `dependency-reduced-pom.xml` removed and ignored; `docs/docs/` flattened; old plans moved to `docs/archive/`.
- ADR 0002 lifts the old "no Vault / PlaceholderAPI / scoreboard" ban and sets the one-plugin strategy.

## Known problems

- UIs look dated: gray filler panes, plain-text Discord replies, plain-name channels (fixed by tracks D, D7-D9).
- 10 `printStackTrace` / `System.out` calls (row V3).
- `backend/` and `supabase/` are parked and unused.

## Next

See `NEXT.md`.
