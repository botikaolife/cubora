# Build log

Builds run by Claude at the owner's request. Maven is offline (`mvn -B -o verify`) on JDK 25.

| Date | Branch | Result | Notes |
|------|--------|--------|-------|
| 2026-12-21 | `claude/major-ii-discord-community` | BUILD SUCCESS, 993 tests, 0 failures | MAJOR-II-01. `target/minecord.jar` built. Not live-tested on Discord or Paper. |
| 2026-12-21 | `claude/major-iii-connected-ecosystem` | BUILD SUCCESS, 1020 tests, 0 failures | MAJOR-III-01. Run with `-DforkCount=4` (about 35 seconds). `target/minecord.jar` built. Not live-tested on Discord or Paper. |
| 2026-12-21 | `claude/major-iv-server-modes` | BUILD SUCCESS, 1064 tests, 0 failures | MAJOR-IV-01. Run with `-DforkCount=4`. `target/minecord.jar` built. Not live-tested on Paper. |
