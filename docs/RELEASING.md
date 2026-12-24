# Releasing a version

Only the owner releases. Nothing here happens by itself: a pushed tag does not publish anything.

## Before

1. All pull requests of the version are merged into `main`.
2. In `plugin/pom.xml`, set `<version>` (the launcher takes it from the tag), and `project.build.outputTimestamp` to today.
3. In `CHANGELOG.md`, write what is new for users under `## [<version>] - <date>`. This text becomes the release page.
4. `cd plugin && mvn -B -q verify` passes. Building the same source twice gives the same jar (`sha256sum target/cubora.jar`).
5. The download links in `README.md` and `INSTALL.md` name the files this release makes (`Cubora-Launcher-Windows.exe` and so on, `cubora.jar`). The release stops if they don't.
6. `python3 tools/list-permissions.py` names no problem.
7. Go through the list below on a test server.
8. Run **Launcher installers** under Actions on GitHub. It runs the plugin tests, installs the launcher on Windows, macOS and Linux and lets it start a real server. Its screenshots are at the bottom of the run.

## Test list

Things that automatic tests can't show. Do them once with a real bot and at least two people.

- [ ] A fresh Paper server: Cubora starts, `/setup` works, `/cubora check` has nothing to fix
- [ ] A copy of a server with an older Cubora: it upgrades, homes and balances are still there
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

## The Windows warning

The installer is not signed, so Windows shows “Windows protected your PC”. Nothing free removes it today; these are the two free ways there, and both need the owner's own accounts.

1. **Microsoft Store.** Registering as an individual developer [is free](https://learn.microsoft.com/windows/apps/publish/whats-new-individual-developer), and Microsoft signs an MSIX package itself, so people who install from the Store see [no warning](https://learn.microsoft.com/windows/apps/package-and-deploy/code-signing-options). Needed: register with a Microsoft account and an identity check, reserve the name, then add an `appx` target to `launcher/package.json` with the publisher values Partner Center shows, and try the packaged app (starting a server from inside a package is untested). The `.exe` download on GitHub still warns.
2. **SignPath Foundation** signs open source projects for free. [Its terms](https://signpath.org/terms) ask for an existing release, multi-factor sign-in, a “Code signing policy” on the home and download pages, and manual approval of each release; it also expects the project to be somewhat known. Signed downloads can still warn until Windows has seen them often enough.

## Release

1. Create the tag on `main`, for example `v1.0.0-beta.2`, and push it.
2. On GitHub: Actions, **Manual Release**, Run workflow. Enter the tag and choose `yes`.
3. The workflow stops unless the tag is on `main`, matches the version in the pom and has a section in the changelog. It runs all tests, builds the launcher for each system and publishes everything with checksums.
4. Check the download, then announce it.

If a release turns out to be broken, don't replace its jar. Mark it as a pre-release with a note, fix the problem and release the next number.
