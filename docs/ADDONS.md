# Make your own addon

An addon is a normal Paper plugin that talks to Cubora. Put its `.jar` next to `cubora.jar` and restart the server. You don't change Cubora's code, and you don't need to send anything to this repository.

A working one is in [`examples/addon`](../examples/addon): it adds `/myaddon` and pays 50.00 to the winner of an arena match.

## Build it

You need JDK 17 or newer, [Maven](https://maven.apache.org/) and Git.

```bash
git clone https://github.com/botikaolife/minecord.git
cd minecord/plugin
mvn -q install -DskipTests
cd ../examples/addon
mvn -q package
```

Copy `examples/addon/target/myaddon.jar` into your server's `plugins` folder and restart. Type `myaddon` in the console: it should answer `Cubora answers.`

## Make it yours

1. Copy the `examples/addon` folder to a place of your own.
2. In `pom.xml`, change `groupId`, `artifactId` and `version`.
3. Rename the package and the `MyAddon` class, and put the new names in `plugin.yml`.
4. Write your feature, then `mvn -q package` again.

## What you can do

| You want to | Use |
|---|---|
| React when something happens (a claim, a link, a match, a punishment) | [the events](API.md#events) |
| Give or take money | `cubora.economy()` |
| Know a player's rank, clan or Discord account | `CuboraApi` |
| Stop land claims or random teleports in some places | [`guardLand`](API.md#keeping-cubora-out-of-places) |
| Add commands, items, mobs, menus | Paper itself, as in any plugin |

Everything Cubora offers is in the [developer API](API.md). Use only the classes in `com.mcserver.discordbot.api`: the rest can change with any release.

If your addon should also run without Cubora, write `softdepend` instead of `depend` in `plugin.yml`, and keep the code that names Cubora classes in a class of its own that you only load when Cubora is there.

## Licence

Cubora is AGPL-3.0-or-later, but your addon can have any licence you choose, as long as it only uses what is public: the developer API (`com.mcserver.discordbot.api` and its subpackages), the HTTP API, events, commands, permissions and placeholders. `NOTICE.md` in the main folder grants this. A change to Cubora itself stays AGPL.

The example in `examples/addon` is [MIT-0](../examples/addon/LICENSE): copy it and do what you like with it, without naming anyone.
