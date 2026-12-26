# Challenges, One Block and Manhunt

They need the module `worlds` ([WORLDS.md](WORLDS.md)), and making the world switches everything on that it needs.

## Challenges: a world where something is different

```
/worlds create fun
/challenge set many-drops,start-gift
/challenge start
```

A Challenges world is an ordinary survival world where something is different. In commands and settings a challenge is also called a twist, and `/twist` is the same as `/challenge`.

**Nothing happens until somebody starts it.** Whoever comes in reads what is chosen, and clicks **Start** or types `/challenge start`. After a countdown (`twists.swap-countdown`) it is morning, everyone is healthy, and the challenge explains itself in the chat. `/challenge stop` ends it, and so does a restart or five minutes without players. After the first death of a round at night a new day begins. Every player may choose and start (`twists.swap-anyone`; off: only staff).

At first the choice is `random`: a new one is drawn every 20 minutes of play (`twists.random-minutes`), and `/challenge roll` draws at once. Whoever comes alone into such a world is asked what to play (`twists.pick-on-join`), and `/challenge pick` opens that list again. Staff can tick several at once in the menu of `/challenge` (two that don't go together, such as tiny and giant, replace each other). In that menu a right click on the tiny players switches between usual and tiny legs. `/worlds set <world> twist <challenge>` gives any world one, also from the console.

| Challenge | What happens |
|---|---|
| `tiny` | Everyone is 10 times smaller but moves and jumps as usual, and walks up a single block (`twists.tiny-times`, up to 16). Minecraft 1.20.5 or newer |
| `tiny-real` | As small, with tiny legs: slow, and a single block is too high to jump. Minecraft 1.20.5 or newer |
| `giant` | Everyone is 10 times bigger (`twists.giant-times`, up to 16). Minecraft 1.20.5 or newer |
| `break-all` | Break a block, and every block of its kind within 12 blocks breaks too, 3000 at most. You get up to 256 of each drop |
| `copy-world` | Every block you place or break is placed or broken at the same place of the 48 chunks around too, where they are loaded. Copied chests are empty, copied breaking drops nothing |
| `grow-minutes` | Every minute you grow, up to ten times. Dying makes you small again. Minecraft 1.20.5 or newer |
| `craft-bomb` | Everything you craft explodes after 10 seconds, in your pocket, on the ground or where you placed it. In a chest it stays quiet |
| `block-gone` | Every 15 seconds one random kind of block near a player is announced, and is gone around everyone for 8 seconds |
| `mob-double` | A creature you kill comes back twice, then four times, then eight times. Each kind counts by itself, and there are never more than 40 around |
| `random-drops` | Every kind of block drops one random item, the same until the challenge ends |
| `stack-drops` | Every block drops a whole stack. With 300 things on the ground of a chunk, blocks drop as usual |
| `many-drops` | Every block and creature drops 100 times as much (`twists.drops-times`); things that don't stack ten times at most |
| `super-luck` | One block in eight and every second creature drops a treasure on top, and ores drop four times as much |
| `start-gift` | Everyone gets tools, food, a bed and one big surprise, once in each world. Goes with any other challenge. Never drawn at random |
| `random-item` | Every 30 seconds each player gets a random item |
| `item-hunt` | Everyone looks for the same item. Who has it first gets a point, and five points win |
| `lava-floor` | Earth, stone and sand burn after three seconds. Everyone gets 32 planks and 20 seconds |
| `one-block` | Only one kind of block is safe to stand on, a new one every two minutes. Everyone gets 16 of it each time |
| `random-effect` | Every minute each player gets a random potion effect, bad ones for 20 seconds |
| `shared-health` | Everyone shares one health bar. Takes two players |
| `swap` | Death swap: players swap places every 5 minutes (`twists.swap-minutes`). Whoever dies within 30 seconds in the place you came from is your point. Takes two players |
| `letters` | Every minute one letter is drawn. When the countdown ends, every block around the players that does not start with it is gone for 3 seconds |
| `say-it` | Write the name of a block in the chat, and it is gone around everyone for 8 seconds (once every 20 seconds) |
| `rising-lava` | A line of heat rises 80 blocks, one every 6 seconds (`twists.lava-seconds`), and burns whoever is below it. Who dies is out, the last one wins. No block changes |
| `grow` | Every 20 blocks you break, you grow. Dying makes you small again. Minecraft 1.20.5 or newer |
| `faster` | Every minute you run faster and jump higher, for 15 minutes. Dying makes you slow again. Jumping higher needs Minecraft 1.20.5 |
| `level-hearts` | You start with three hearts, and every XP level is one more, up to 40 |
| `our-sounds` | The sounds recorded in the launcher are heard in this world only, and each friend with recordings of their own uses them when hurt, dying, eating or levelling up. Switches the module `sounds` on. Needs no start, and is never drawn at random |

Minecraft itself allows 16 times bigger or smaller at most.

Things from a fun world never leave it, and shops can't be switched on there, because some twists give things for free. If you give an ordinary world such a twist, its players keep what they get.

`letters`, `say-it` and `block-gone` take real blocks away for a few seconds and put them back as they were. Chests, signs and other blocks that hold something stay. If the server crashes in those seconds, the blocks can stay gone. `break-all` and `copy-world` change the world for good, but not where land claims or spawn protection forbid it.

## One Block

```
/worlds create oneblock
```

One block in the sky. Break it and the next one is there; after 100 blocks come caves and ores, then snow, desert, jungle, the Nether, the End, and from 1000 everything mixed. Now and then the block is a chest, and creatures appear on it. It is the module `oneblock`. The count is kept in the world, so `/worlds renew oneblock` starts over.

- Who falls into the void is put back on the block with everything they carry (`oneblock.void-rescue`).
- **One island or many:** `/worlds set oneblock oneblock own` gives every player a block of their own, 256 blocks from the next one, and `together` brings everyone back to one. Staff are asked when they first come in, and it is on the Worlds page of the launcher.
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

**Every round gets a new map.** The map of the round before is deleted then, with everything on it; `manhunt.keep-maps` keeps it on the disk. Making the map pauses the server for 5 to 20 seconds. Manhunt can also have a challenge, which begins and ends with the hunt: `/worlds set manhunt twist tiny`.

## Write your own challenge

In the code a challenge is called a twist. It is one class in `plugin/src/main/java/com/mcserver/discordbot/game/twist/`.

1. Copy a twist that is close to your idea. `SharedHealthTwist` reacts to something that happens, `EffectTwist` does something every minute, `SizeTwist` changes the players.
2. Give it an `INFO` with an id, a name, one sentence, an icon and `.how(...)`: the lines everyone reads when it begins. `.atLeast(2)` is for what takes two players. The id is stored, so it can't change later.
3. Add it to the list in `Twists.java`.
4. Add a line to the table above, and run `python3 tools/list-messages.py`.
5. Run `mvn -B -q verify`, then play it: `/twist set <your-id>`.

What you can count on:

- `@EventHandler` methods hear only what happens in the world with the twist.
- Each world has its own object, so fields are the memory of that world. They are gone after a restart.
- `second()` runs every second, `enter(player)` when someone comes, `leave(player)` when someone goes or the twist ends. **Undo there what you did to the player.**
- `stage.players()` are those who play right now, `stage.later(ticks, ...)` waits, `stage.hint(player, text)` shows a line above the hotbar.
- `stage.finish(why)` ends the challenge, for example because somebody won, see `ItemHuntTwist`.
- `Boosts` changes size, speed, reach or gravity, and never writes that to the player's file.

Please keep it kind to the server: no work on many blocks or creatures every tick, and a limit on everything that you spawn or drop. The oldest version is Minecraft 1.20.1; for anything newer use `.needs(...)` as in `GrowTwist`.

## Hide among the sheep

Switch the module `sheep` on (`/settings set sheep.enabled on`). Players type `/sheep join`, then an operator stands on open, flat ground and types `/sheep start`, or `/sheep start 2` for two seekers. It takes at least two players.

- Everyone but the seeker looks like a white sheep among 30 real ones, and walks at a sheep's pace.
- Sneaking lets your sheep graze. F (swap hands) makes it baa.
- The seeker is blind for 15 seconds, then hits the sheep they think are players. After 5 real sheep the seeker is out.
- The hidden sheep win when the 4 minutes are over.

Nothing is stored and nobody gets hurt. The numbers are settings: `sheep.flock`, `sheep.radius`, `sheep.minutes`, `sheep.head-start`, `sheep.guesses`.
