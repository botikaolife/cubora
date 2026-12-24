'use strict';

/** What "/cubora load" answers: one line per world. The plugin's side is LoadReport.java. */

const HEAD = 'Cubora load: ';
const WORLD = 'Cubora load world: ';

const isLoadLine = (text) => text.startsWith(HEAD) || text.startsWith(WORLD);

/**
 * The worlds, the heaviest first, each with its share. The share is an estimate, as Minecraft does not measure
 * worlds: a loaded chunk counts once, a creature or item three times, since those move and think.
 * Null when the answer is not complete, for example from an older plugin.
 */
function parse(lines) {
  try {
    const head = lines.filter((line) => line.startsWith(HEAD)).map((line) => JSON.parse(line.slice(HEAD.length))).at(-1);
    const list = lines.filter((line) => line.startsWith(WORLD)).map((line) => JSON.parse(line.slice(WORLD.length)));
    if (!head || head.version !== 1 || list.length !== head.count) return null;
    const weight = (one) => one.chunks + 3 * one.things;
    const total = list.reduce((sum, one) => sum + weight(one), 0) || 1;
    return list.map((one) => ({ ...one, share: Math.round((weight(one) / total) * 100) })).sort((a, b) => b.share - a.share);
  } catch {
    return null;
  }
}

module.exports = { isLoadLine, parse };
