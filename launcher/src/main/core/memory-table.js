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

module.exports = { TABLE, recommended };
