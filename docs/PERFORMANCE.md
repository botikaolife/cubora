# How much memory a server needs

The launcher suggests an amount from how many play at once:

| Playing at once | Memory for the server |
|---|---|
| up to 10 | 2 GB |
| 11 to 20 | 3 GB |
| more than 20 | 4 GB (not measured) |

This is the number on the memory slider, the most Java may use for the game. The whole server process takes somewhat more. Add the memory of Minecraft itself (about 4 GB) if you play on the same computer, and more for large plugins.

The setup also guesses how many players the computer itself can manage, from its memory and processor threads (`capacity` in `memory-table.js`). That is a rough guess, not a measurement; a higher number is allowed, with a warning.

## What was measured

Paper 1.21.11 with the Cubora plugin and its default features, no Discord bot, view distance 10. Each test player walked away from the others into land that did not exist yet, which is the heaviest ordinary thing players do. 2.5 minutes each, in a cloud machine with 4 processor threads.

| Test players | Memory in use after clean-up | Whole server process | Lowest speed (20 is full) |
|---|---|---|---|
| 1 | 435 MB | 1.6 GB | 20.0 |
| 5 | 773 MB | 2.1 GB | 19.6 |
| 10 | 895 MB | 2.3 GB | 19.7 |
| 20 | 1027 MB | 2.4 GB | 19.6 |

Then with the suggested amounts: 10 players with 2 GB ran at 19.9 or better, and 20 players with 3 GB at 19.9 or better. Spreading 10 players over three worlds did not need more memory.

Processor use was about one thread with 1 player and about two with 5 to 20.

**Limits of this test:** the runs were short, so it says nothing about servers that are on for days, large redstone builds or mob farms. The test players did not fight or build. Extra plugins were not measured, and neither was a home computer. Nobody's data was collected: these are our own test runs.
