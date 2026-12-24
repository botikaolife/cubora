'use strict';

/**
 * How much memory to give a server, by how many play at once. From measurements with test players, see
 * docs/PERFORMANCE.md; change both together. The last row was not measured.
 */
const TABLE = [
  { players: 10, mb: 2048 },
  { players: 20, mb: 3072 },
  { players: Infinity, mb: 4096 },
];

const recommended = (players) => TABLE.find((row) => (Number(players) || 1) <= row.players).mb;

/**
 * Roughly how many can play on this computer, from its memory and processor threads. A guess that leaves room for the
 * system and Minecraft itself; above 20 nothing was measured.
 */
function capacity(totalMb, threads) {
  const gigabytes = Math.round(totalMb / 1024);
  const byMemory = gigabytes < 6 ? 5 : gigabytes < 8 ? 10 : gigabytes < 12 ? 20 : gigabytes < 24 ? 40 : 60;
  const byThreads = threads < 4 ? 10 : threads < 8 ? 30 : 60;
  return Math.min(byMemory, byThreads);
}

module.exports = { TABLE, capacity, recommended };
