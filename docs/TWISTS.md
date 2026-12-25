# Fun worlds and Manhunt

Both need the module `worlds` ([WORLDS.md](WORLDS.md)), and making the world switches everything on that it needs.

## Chaos Modes: a world where something is different

```
/worlds create fun
/twist add tiny
/twist add random-drops
```

A Chaos Modes world is an ordinary survival world where something is different. Its modes are called twists in commands. Whoever comes into one while it is empty is asked what to play, or to be surprised (`twists.pick-on-join`). At first it is `random`: a new one is drawn every 20 minutes of play (`twists.random-minutes`), and `/twist roll` draws at once. A world can have several at once: `/twist` opens a menu where you tick them (two that change the same thing, such as tiny and giant, replace each other). In that menu a right click on the tiny players switches between usual and tiny legs. `/twist set tiny,lava-floor` sets them in one go, and `/worlds set <world> twist <twist>` gives any world one, also from the console.

| Twist | What happens |
|---|---|
| `tiny` | Everyone is 10 times smaller but moves and jumps as usual, and walks up a single block (`twists.tiny-times`, up to 16). Minecraft 1.20.5 or newer |
| `tiny-real` | As small, with tiny legs: slow, and a single block is too high to jump. Minecraft 1.20.5 or newer |
| `giant` | Everyone is 10 times bigger (`twists.giant-times`, up to 16). Minecraft 1.20.5 or newer |
| `random-drops` | Every block drops a random item |
| `stack-drops` | Every block drops a whole stack. With 300 things on the ground of a chunk, blocks drop as usual |
| `lava-floor` | Earth, stone and sand burn after three seconds |
| `one-block` | Only one kind of block is safe to stand on, a new one every two minutes |
| `random-effect` | Every minute each player gets a random potion effect |
| `shared-health` | Everyone shares one health bar |
| `swap` | Death swap: waits until somebody types `/twist start` (or clicks the button in the chat), counts down and needs two players; `/twist stop` ends it (`twists.swap-anyone`, `twists.swap-countdown`). Then players swap places every 5 minutes (`twists.swap-minutes`). Whoever dies within 30 seconds in the place you came from is your point |
| `letters` | Every minute one letter is drawn. When the countdown ends, every block around the players that does not start with it is gone for 3 seconds |
| `say-it` | Write the name of a block in the chat, and it is gone around everyone for 8 seconds (once every 20 seconds) |
| `rising-lava` | A line of heat rises one block every 6 seconds (`twists.lava-seconds`) and burns whoever is below it. No block changes |
| `grow` | Every 20 blocks you break, you grow. Dying makes you small again. Minecraft 1.20.5 or newer |
| `our-sounds` | The sounds recorded in the launcher are heard in this world only, and each friend with recordings of their own uses them when hurt, dying, eating or levelling up. Switches the module `sounds` on. Never drawn at random |

Minecraft itself allows 16 times bigger or smaller at most.

Things from a fun world never leave it, and shops can't be switched on there, because some twists give things for free. If you give an ordinary world such a twist, its players keep what they get.

`letters` and `say-it` take real blocks away for a few seconds and put them back as they were. Chests, signs and other blocks that hold something stay. If the server crashes in those seconds, the blocks can stay gone.

## One Block

```
/worlds create oneblock
```

One block in the sky. Break it and the next one is there; after 100 blocks come caves and ores, then snow, desert, jungle, the Nether, the End, and from 1000 everything mixed. Now and then the block is a chest, and creatures appear on it. It is the module `oneblock`. The count is kept in the world, so `/worlds renew oneblock` starts over.

- Who falls into the void is put back on the block with everything they carry (`oneblock.void-rescue`).
- `oneblock.together` off gives every player a block of their own, 256 blocks from the next one.
- `oneblock.chests`, `oneblock.creatures` and `oneblock.phase-percent` (50 = twice as fast) change what comes.

## Manhunt

```
/worlds create manhunt
```

1. Players type `/manhunt join`, from any world.
2. Staff type `/manhunt start`. One runner is drawn. `/manhunt start random 2` draws two, `/manhunt start Alex Sam` chooses, and in the menu of `/manhunt` you click who runs.
3. Everyone starts with empty hands. The hunters stand still for 30 seconds (`manhunt.head-start`).
4. The hunters' compass points at the nearest runner. If the runner is in another dimension, it points at where they left this one.
5. The runners win when the dragon dies or when `manhunt.minutes` are over (0 = no limit), the hunters when every runner has died.

Whoever was caught watches the rest. Whoever comes later joins the hunters. A runner who loses the connection has 5 minutes to come back (`manhunt.rejoin-minutes`). A restart ends the round.

**Every round gets a new map.** The map of the round before is deleted then, with everything on it; `manhunt.keep-maps` keeps it on the disk. Making the map pauses the server for 5 to 20 seconds. Manhunt can also have a twist: `/worlds set manhunt twist tiny`.

## Write your own twist

A twist is one class in `plugin/src/main/java/com/mcserver/discordbot/game/twist/`.

1. Copy a twist that is close to your idea. `SharedHealthTwist` reacts to something that happens, `EffectTwist` does something every minute, `SizeTwist` changes the players.
2. Give it an `INFO` with an id, a name, one sentence and an icon. The id is stored, so it can't change later.
3. Add it to the list in `Twists.java`.
4. Add a line to the table above, and run `python3 tools/list-messages.py`.
5. Run `mvn -B -q verify`, then play it: `/twist set <your-id>`.

What you can count on:

- `@EventHandler` methods hear only what happens in the world with the twist.
- Each world has its own object, so fields are the memory of that world. They are gone after a restart.
- `second()` runs every second, `enter(player)` when someone comes, `leave(player)` when someone goes or the twist ends. **Undo there what you did to the player.**
- `stage.players()` are those who play right now, `stage.later(ticks, ...)` waits, `stage.hint(player, text)` shows a line above the hotbar.
- A twist that is a game with rounds implements `Twist.Round`, like `SwapTwist`: `/twist start` and `/twist stop` call it.
- `Boosts` changes size, speed, reach or gravity, and never writes that to the player's file.

Please keep it kind to the server: no work on many blocks or creatures every tick, and a limit on everything that you spawn or drop. The oldest version is Minecraft 1.20.1; for anything newer use `.needs(...)` as in `GrowTwist`.

## Hide among the sheep

Switch the module `sheep` on (`/settings set sheep.enabled on`). Players type `/sheep join`, then an operator stands on open, flat ground and types `/sheep start`, or `/sheep start 2` for two seekers. It takes at least two players.

- Everyone but the seeker looks like a white sheep among 30 real ones, and walks at a sheep's pace.
- Sneaking lets your sheep graze. F (swap hands) makes it baa.
- The seeker is blind for 15 seconds, then hits the sheep they think are players. After 5 real sheep the seeker is out.
- The hidden sheep win when the 4 minutes are over.

Nothing is stored and nobody gets hurt. The numbers are settings: `sheep.flock`, `sheep.radius`, `sheep.minutes`, `sheep.head-start`, `sheep.guesses`.
