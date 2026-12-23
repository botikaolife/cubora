# Releasing a version

Only the owner releases. Nothing here happens by itself: a pushed tag does not publish anything.

## Before

1. All pull requests of the version are merged into `main`.
2. In `plugin/pom.xml`, set `<version>` without `-SNAPSHOT`, and `project.build.outputTimestamp` to today.
3. In `CHANGELOG.md`, gather the "Unreleased" sections under `## [1.0.0] - <date>`.
4. `cd plugin && mvn -B -q verify` passes. Building the same source twice gives the same jar (`sha256sum target/minecord.jar`).
5. `python3 tools/list-permissions.py` names no problem.
6. Go through the list below on a test server and note the results in [BUILD_LOG.md](BUILD_LOG.md).
7. Optional: run **Manual CI** under Actions on GitHub.

8. Run **Launcher installers** under Actions on GitHub and try the file for each system you can. The launcher takes its version from the release tag.

## Test list

Things that automatic tests can't show. Do them once with a real bot and at least two people.

- [ ] A fresh Paper server: Minecord starts, `/setup` works, `/minecord check` has nothing to fix
- [ ] A copy of a server with an older Minecord: it upgrades, homes and balances are still there
- [ ] The bot comes online, `/setup` on Discord works, slash commands appear
- [ ] Link and unlink from both sides; chat goes both ways
- [ ] A ticket, a giveaway, a warning and a timeout on Discord
- [ ] `/ops check` and `/mydata` on Discord
- [ ] Homes, teleports, a trade, the shop and a claim with two players
- [ ] A chest shop with two players, a timed group that runs out, and a team game with four players
- [ ] The other plugins you use: `/integrations` shows them as connected
- [ ] `/backup create`, then `/backup restore` and a restart
- [ ] The launcher on Windows, on a Mac and on Linux: install, set up a server with a bot, start, join, back up, restore, close
- [ ] A day with players and no errors in the console

## Release

1. Create the tag on `main`, for example `v1.0.0`, and push it.
2. On GitHub: Actions, **Manual Release**, Run workflow. Enter the tag and choose `yes`.
3. The workflow stops unless the tag is on `main`, matches the version in the pom and has a section in the changelog. It runs all tests, builds the launcher for each system and publishes everything with checksums.
4. Check the download, then announce it.
5. Set the next version with `-SNAPSHOT` in the pom.

If a release turns out to be broken, don't replace its jar. Mark it as a pre-release with a note, fix the problem and release the next number.

## Listing it on plugin sites

Draft pages are in [listings/](listings/).

A listing needs: the name and the summary from `plugin.yml`, the supported versions from [COMPATIBILITY.md](COMPATIBILITY.md), the licence (MIT), a link to the source, and a note that the jar connects to Discord when a token is set. Minecord sends no statistics anywhere.
