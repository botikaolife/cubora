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

/** What Windows and Minecraft itself need next to the server, in GB, and how much is better left free. */
const SYSTEM_GB = 6;
const SPARE_GB = 2;

/** How this computer's memory is split, in whole GB. `server` is what can go to the server without squeezing the rest. */
function share(totalMb) {
  const total = Math.round(totalMb / 1024);
  return { total, system: Math.min(SYSTEM_GB, total), server: Math.max(2, total - SYSTEM_GB - SPARE_GB) };
}

/** [from how many MB, about how many players], the largest first. Above 30 nothing was measured. */
const PLAYERS = [[8192, 60], [6144, 40], [4096, 30], [3072, 20], [2048, 10], [0, 5]];

const byThreads = (threads) => (threads < 4 ? 10 : threads < 8 ? 30 : 60);

/** Roughly how many can play when the server gets this much memory on this processor. */
const players = (mb, threads) => Math.min(PLAYERS.find(([from]) => mb >= from)[1], byThreads(threads));

const estimates = (threads) => PLAYERS.map(([from]) => [from, players(from, threads)]);

module.exports = { SPARE_GB, SYSTEM_GB, TABLE, capacity, estimates, players, recommended, share };
