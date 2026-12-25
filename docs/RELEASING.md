# Releasing a version

Only the owner releases. Nothing here happens by itself: a pushed tag does not publish anything.

## Before

1. All pull requests of the version are merged into `main`.
2. In `plugin/pom.xml`, set `<version>` (the launcher takes it from the tag), and `project.build.outputTimestamp` to today. Put the same version in `examples/addon/pom.xml` (a test reminds you).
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

## The Windows warning and Smart App Control

The `.exe` is not signed. Windows shows “Windows protected your PC”, and on computers with [Smart App Control](https://support.microsoft.com/windows/smart-app-control-faq-285ea03d-fa88-4d56-882e-6698afdb7003) it does not start at all; no exception can be made for one app. Checked in December 2026:

| Way | Cost | For one person in Hungary | Helps |
|---|---|---|---|
| **Microsoft Store**, decided against: the download stays on GitHub | [free](https://learn.microsoft.com/windows/apps/publish/whats-new-individual-developer) | yes, with an ID and a selfie; each version is checked, [up to 3 business days](https://learn.microsoft.com/windows/apps/publish/publish-your-app/msix/app-certification-process) | [no warning](https://learn.microsoft.com/windows/apps/package-and-deploy/code-signing-options), Microsoft signs the package |
| **Certum Open Source certificate**, recommended | [49 euros](https://shop.certum.eu/code-signing.html) for a year, in the cloud | yes: ID check, [a utility bill in their own name](https://support.certum.eu/en/code-signing-required-documents/) and a public page that shows the project is theirs. Everyone sees “Open Source Developer” and their full name. Not for software that is sold | signs the `.exe` on GitHub. [Smart App Control lets it run](https://learn.microsoft.com/windows/apps/develop/smart-app-control/overview); the simpler “Windows protected your PC” can stay until enough people have run it |
| **SignPath Foundation** | free | later: it [checks how known a project is](https://signpath.org/terms), and turns down new ones, for [example](https://github.com/AdamSellin/EasyTab/pull/64) this one. One can apply again | the same as Certum |
| **Microsoft Artifact Signing** | about 10 USD a month | [no](https://learn.microsoft.com/windows/apps/package-and-deploy/code-signing-options): people only in the USA and Canada | |

Another way to download (a `.zip`, winget) does not help: Smart App Control [looks at every program and library itself](https://textslashplain.com/2026/04/28/smart-app-control/), wherever it came from. For the same reason all `.exe` and `.dll` files of the launcher need the signature, not only the installer.

Until the `.exe` is signed, people are told about this in `README.md` (under the download button), `docs/LAUNCHER.md` and the text that `release.yml` puts on a release page. **When it is signed, take those notes away.**

### The Store, if it is ever wanted

The package is ready and was tried. Setting it up, once:

1. Register at [storedeveloper.microsoft.com](https://storedeveloper.microsoft.com) as an individual. Start there, not in Partner Center, or it is not free.
2. In [Partner Center](https://aka.ms/submitwindowsapp) make a new MSIX app and reserve the name **Cubora**. Another name also has to go into `appx.displayName` in `launcher/package.json`.
3. Open **Product management**, **Product identity**. On GitHub, under Settings, Secrets and variables, Actions, **Variables**, add what it shows. None of it is secret.

   | Variable | Value from the page |
   |---|---|
   | `STORE_IDENTITY_NAME` | Package/Identity/Name |
   | `STORE_PUBLISHER` | Package/Identity/Publisher, with the `CN=` |
   | `STORE_PUBLISHER_NAME` | Package/Properties/PublisherDisplayName |

### Each version

1. Run **Launcher installers**. The job `store` installs the package on Windows and runs a real server from inside it. Its result is `store-package` at the bottom of the run.
2. Unzip it and upload `Cubora-Store.appx` in Partner Center. Windows does not open this file by itself, because Microsoft signs it only after the upload.
3. The Store number differs from the version: 1.0.0-beta.2 is 1.0.2.0 and 1.0.0 is 1.0.99.0 (`launcher/tools/store-version.js`).

For the listing: category **Utilities & tools**, not a game. Privacy policy: the address of [PRIVACY.md](PRIVACY.md) on GitHub. For `runFullTrust`: “Desktop app that starts a Minecraft server the user set up, as a separate Java process.” The description has to begin with what the app needs, and carry [Mojang's sentence](https://www.minecraft.net/usage-guidelines):

> Needs Minecraft: Java Edition to play, and downloads the Paper server and Java when you set up a server. Optional: a Discord bot, playit.gg and Google Drive.
>
> Launch your own Minecraft server within minutes and play with friends. Start from plain survival, then add worlds, game modes, plugins and your own sounds. Free and open source.
>
> NOT AN OFFICIAL MINECRAFT PRODUCT. NOT APPROVED BY OR ASSOCIATED WITH MOJANG OR MICROSOFT.

## The phone app

- **The page:** the codes of phone control lead to `https://botikaolife.github.io/cubora/phone/`. In the repository's Settings, Pages, choose **GitHub Actions** as the source, once. From then on `phone-page.yml` puts every change of `phone-app/web` there. Its address is in `launcher/src/main/core/sources.js`; phones that were paired keep the old one.
- **The Android app:** Android installs an update only when it is signed with the same key. Make one with `keytool -genkeypair -keystore key.jks -alias cubora -keyalg RSA -keysize 3072 -validity 10000 -dname CN=Cubora`, keep the file and its password somewhere safe, and add the Actions **secret** `PHONE_KEYSTORE`: the password, a colon, and the file as base64 (`echo "$PASSWORD:$(base64 -w0 key.jks)"`). Without it the app is built for trying out and left out of the files of a run, and a release stops: the README links to the app. The app looks for its update in the latest release (`Cubora-Phone.apk` there and a tag like `v1.2.3`).

## Release

1. Create the tag on `main` with a [new release](https://github.com/botikaolife/cubora/releases/new), for example `v1.0.0-beta.3`. Tick **Set as a pre-release**: the download links then lead to the last version until the files of this one are there. The workflow below takes the tick away.
2. On GitHub: Actions, **Manual Release**, Run workflow. Enter the tag and choose `yes`.
3. The workflow stops unless the tag is on `main`, matches the version in the pom and has a section in the changelog. It runs all tests, builds the launcher for each system and publishes everything with checksums.
4. Check the download, then announce it.

If a release turns out to be broken, don't replace its jar. Mark it as a pre-release with a note, fix the problem and release the next number.
