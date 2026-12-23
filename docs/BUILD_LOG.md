# Build log

Builds run by Claude at the owner's request. Maven is offline (`mvn -B -o verify`) on JDK 25.

| Date | Branch | Result | Notes |
|------|--------|--------|-------|
| 2026-12-21 | `claude/major-ii-discord-community` | BUILD SUCCESS, 993 tests, 0 failures | MAJOR-II-01. `target/minecord.jar` built. Not live-tested on Discord or Paper. |
| 2026-12-21 | `claude/major-iii-connected-ecosystem` | BUILD SUCCESS, 1020 tests, 0 failures | MAJOR-III-01. Run with `-DforkCount=4` (about 35 seconds). `target/minecord.jar` built. Not live-tested on Discord or Paper. |
| 2026-12-21 | `claude/major-iv-server-modes` | BUILD SUCCESS, 1064 tests, 0 failures | MAJOR-IV-01. Run with `-DforkCount=4`. `target/minecord.jar` built. Not live-tested on Paper. |
| 2026-12-21 | `claude/project-thread-kalkof` | BUILD SUCCESS, 1064 tests, 0 failures | Paper 1.20.1 and newer. Online build on JDK 21 against the 1.20.1 API. The jar was started on Paper 1.20.1, 1.21.11, 26.3 and 26.4.1 with nearly all gameplay modules on, but without players or a Discord bot. Commands, heart changes, potion checks and plot and island worlds worked on all four. |
| 2026-12-22 | `claude/project-thread-kvvfr9` | BUILD SUCCESS, 1089 tests, 0 failures | MAJOR-V-01. JDK 21, `-DforkCount=4`. Started on Paper 1.20.1, 1.21.11, 26.3 and 26.4.1. Four scripted players tried friends, parties and clans on 1.20.1 and 1.21.11 (35 checks each), and a clan survived a restart on 1.20.1. No players on 26.x and no Discord bot. |
| 2026-12-22 | `claude/project-thread-gdh9bp` | BUILD SUCCESS, 1109 tests, 0 failures | MAJOR-VI-01. JDK 21, `-DforkCount=4`. Scripted players played all games except Free for all, and all five event types, on Paper 1.20.1 and 1.21.11, with quitting, switching off, stopping and killing the server mid-match. On 26.3 and 26.4.1 the plugin started and a goal and a boss ran without players. No Discord bot. |
| 2026-12-22 | `claude/project-thread-5dp7d7` | BUILD SUCCESS, 1136 tests, 0 failures | MAJOR-VII-01. JDK 21, `-DforkCount=4`. Two scripted players on Paper 1.20.1 and 1.21.11 (85 checks each): rules, schedules, templates, cooldowns, retries, limits, loops, limited staff, custom commands, menus and their editor, bundles, broken files, switching off, and killing and stopping the server. On 26.3 and 26.4.1 only from the console (11 checks each). The rank, achievement, link, match and server event triggers were not tried. The owner-only rule for Discord was added after the server tests. No Discord bot. |
