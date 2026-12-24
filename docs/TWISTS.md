# Fun worlds and Manhunt

Both need the module `worlds` ([WORLDS.md](WORLDS.md)), and making the world switches everything on that it needs.

## A world with a funny twist

```
/worlds create fun
/twist set tiny
```

A fun world is an ordinary survival world where something is different. At first the twist is `random`: a new one is drawn every 20 minutes of play (`twists.random-minutes`), and `/twist roll` draws at once. `/twist` opens a menu, and `/worlds set <world> twist <twist>` gives any world a twist, also from the console.

| Twist | What happens |
|---|---|
| `tiny` | Everyone is 10 times smaller (`twists.tiny-times`, up to 16). Minecraft 1.20.5 or newer |
| `giant` | Everyone is 10 times bigger (`twists.giant-times`, up to 16). Minecraft 1.20.5 or newer |
| `random-drops` | Every block drops a random item |
| `stack-drops` | Every block drops a whole stack. With 300 things on the ground of a chunk, blocks drop as usual |
| `lava-floor` | Earth, stone and sand burn after three seconds |
| `one-block` | Only one kind of block is safe to stand on, a new one every two minutes |
| `random-effect` | Every minute each player gets a random potion effect |
| `shared-health` | Everyone shares one health bar |
| `gravity` | Gravity grows every minute, then starts again. Minecraft 1.20.5 or newer |
| `exploding-mobs` | Creatures you kill explode |
| `surprise-mobs` | One block in ten has a creature inside |
| `swap` | Players swap places every 5 minutes (`twists.swap-minutes`) |
| `mixed-mobs` | New creatures have all sizes. Minecraft 1.20.5 or newer |

Minecraft itself allows 16 times bigger or smaller at most.

Things from a fun world never leave it, and shops can't be switched on there, because some twists give things for free. If you give an ordinary world such a twist, its players keep what they get.

## Manhunt

```
/worlds create manhunt
```

1. Players type `/manhunt join`, from any world.
2. Staff type `/manhunt start`. One runner is drawn. `/manhunt start random 2` draws two, `/manhunt start Alex Sam` chooses, and in the menu of `/manhunt` you click who runs.
3. Everyone starts with empty hands. The hunters stand still for 30 seconds (`manhunt.head-start`).
4. The hunters' compass points at the nearest runner. If the runner is in another dimension, it points at where they left this one.
5. The runners win when the dragon dies, the hunters when every runner has died.

Whoever was caught watches the rest. Whoever comes later joins the hunters. A runner who loses the connection has 5 minutes to come back (`manhunt.rejoin-minutes`). A restart ends the round.

**Every round gets a new map.** The map of the round before is deleted then, with everything on it; `manhunt.keep-maps` keeps it on the disk. Making the map pauses the server for 5 to 20 seconds. Manhunt can also have a twist: `/worlds set manhunt twist tiny`.

## Write your own twist

A twist is one class in `plugin/src/main/java/com/mcserver/discordbot/game/twist/`.

1. Copy a twist that is close to your idea. `BoomTwist` reacts to something that happens, `EffectTwist` does something every minute, `SizeTwist` changes the players.
2. Give it an `INFO` with an id, a name, one sentence and an icon. The id is stored, so it can't change later.
3. Add it to the list in `Twists.java`.
4. Add a line to the table above, and run `python3 tools/list-messages.py`.
5. Run `mvn -B -q verify`, then play it: `/twist set <your-id>`.

What you can count on:

- `@EventHandler` methods hear only what happens in the world with the twist.
- Each world has its own object, so fields are the memory of that world. They are gone after a restart.
- `second()` runs every second, `enter(player)` when someone comes, `leave(player)` when someone goes or the twist ends. **Undo there what you did to the player.**
- `stage.players()` are those who play right now, `stage.later(ticks, ...)` waits, `stage.hint(player, text)` shows a line above the hotbar.
- `Boosts` changes size, speed, reach or gravity, and never writes that to the player's file.

Please keep it kind to the server: no work on many blocks or creatures every tick, and a limit on everything that you spawn or drop. The oldest version is Minecraft 1.20.1; for anything newer use `.needs(...)` as in `GravityTwist`.
