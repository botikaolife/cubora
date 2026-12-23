# Developer API

For plugins that want to ask Minecord something or hear what happens. The classes are in `com.mcserver.discordbot.api` inside `minecord.jar`; everything outside that package can change at any time.

## Getting started

Build Minecord once with `cd plugin && mvn -q install`, then add it as a dependency you don't ship:

```xml
<dependency>
    <groupId>com.mcserver</groupId>
    <artifactId>minecord</artifactId>
    <version>1.0.0</version>
    <scope>provided</scope>
</dependency>
```

In your `plugin.yml`: `softdepend: [Minecord]`.

```java
MinecordApi minecord = Bukkit.getServicesManager().load(MinecordApi.class);
if (minecord == null) return; // not installed, or the owner switched the api module off
minecord.economy().ifPresent(money ->
        money.deposit(this, player.getUniqueId(), 500, "Daily quiz").thenAccept(result -> {
            if (result == MinecordEconomy.Result.OK) player.sendMessage("You got " + money.format(500));
        }));
```

- Ask for the service when you need it and don't keep it: an owner can switch it off and on.
- Call it on the main thread. Futures finish on the main thread, so never wait for one with `get()` or `join()`. The server would stop.
- Money is in whole cents. Every change names your plugin in `/ecolog`. The owner can forbid changes with `api.money-changes`; you then get `NOT_ALLOWED`.

`MinecordApi` also answers: linked Discord account and back, rank, clan, who owns a claim, any `%minecord_...%` placeholder, and whether a module runs.

## Events

All are ordinary Bukkit events in `com.mcserver.discordbot.api.event`, sent on the main thread. The owner can switch them off with `api.events`.

| Event | When |
|---|---|
| `MinecordClaimEvent` | Before a player or faction claims a chunk. Can be cancelled |
| `MinecordLinkEvent` | A Discord account was linked or unlinked |
| `MinecordPunishmentEvent` | A ban, kick, mute or warning was given, in Minecraft or from Discord |
| `MinecordAchievementEvent` | Someone unlocked an achievement |
| `MinecordGameEventEvent` | A server event started or ended |
| `MinecordMatchEndEvent` | An arena match has a result |
| `MinecordModuleEvent` | A module was switched on or off |

There is no event for changed balances: money moves in too many places at once for a promise that none is missed. Ask for the balance instead.

## Keeping Minecord out of places

```java
minecord.guardLand(this, (player, at, use) -> !myPlugin.isProtected(at));
```

Every guard is asked before land is claimed and before a random teleport. It disappears when your plugin is disabled. A guard that throws counts as a no.

## Promises

- `MinecordApi.VERSION` is 1. Within one version, methods and events are only added, never changed or removed. A change that can break a plugin raises it and is named in the changelog.
- The database tables are not part of the API. They change with updates.
