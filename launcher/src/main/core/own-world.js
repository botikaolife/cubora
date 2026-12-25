'use strict';

/**
 * A world the user brings: a folder, or the content of a zip. It becomes the first world of a new server, or takes the
 * place of a world Cubora has just made. The original is only read, and what is replaced is moved aside, not deleted.
 */

const fs = require('node:fs');
const path = require('node:path');
const importing = require('./importing');
const { UserError } = require('./net');

/** What holds the map itself. Data packs stay behind: they can run commands on the server. */
const MAP = ['region', 'entities', 'poi'];
/** What comes along when it becomes the first world, besides the map. */
const MAIN = [...MAP, 'level.dat', 'data', 'DIM-1', 'DIM1', 'dimensions', 'playerdata', 'stats', 'advancements'];
const SIDES = [['_nether', 'DIM-1', 'the_nether'], ['_the_end', 'DIM1', 'the_end']];

const exists = (...parts) => fs.existsSync(path.join(...parts));

/** Folders with a level.dat, the nearest first: a zip often has a folder or two around the world. */
async function candidates(folder, depth) {
  if (exists(folder, 'level.dat')) return [folder];
  if (!depth) return [];
  const out = [];
  for (const entry of await fs.promises.readdir(folder, { withFileTypes: true })) {
    if (entry.isDirectory()) out.push(...await candidates(path.join(folder, entry.name), depth - 1));
  }
  return out;
}

/** Where the Overworld of this world has its files: newer Minecraft keeps it one level deeper. */
const overworld = (world) => (exists(world, 'dimensions', 'minecraft', 'overworld', 'region') ? path.join(world, 'dimensions', 'minecraft', 'overworld') : world);

/** Tells what was chosen. Throws when there is no world in it. */
async function inspect(chosen) {
  if (typeof chosen !== 'string' || !path.isAbsolute(chosen)) throw new UserError('Choose the folder of your world.');
  const found = (await candidates(chosen, 2).catch(() => [])).filter((one) => !/(_nether|_the_end)$/.test(one));
  if (!found.length) throw new UserError('There is no Minecraft world in this. A world has a file called level.dat.');
  if (found.length > 1) throw new UserError(`There are several worlds in this (${found.map((one) => path.basename(one)).join(', ')}). Choose the folder of one.`);
  const [folder] = found;
  if (!exists(overworld(folder), 'region')) throw new UserError('This world has no land in it yet (no "region" folder). Play it once, then add it.');
  const size = (await sources(folder)).reduce((sum, file) => sum + file.size, 0);
  return { folder, name: path.basename(folder).slice(0, 32), version: await importing.worldVersion(folder), size };
}

/** Every file that would come along as the first world, with where it goes, from the top of the world folder. */
async function sources(world) {
  const parts = [...MAIN.map((name) => [path.join(world, name), name]),
    ...SIDES.map(([suffix, dim]) => [path.join(`${world}${suffix}`, dim), dim])];
  const out = [];
  for (const [from, to] of parts) {
    if (!fs.existsSync(from) || (to.startsWith('DIM') && from !== path.join(world, to) && exists(world, to))) continue;
    if ((await fs.promises.stat(from)).isFile()) out.push({ from, to, size: (await fs.promises.stat(from)).size });
    else out.push(...(await importing.files(from, (inner) => path.basename(inner) === 'session.lock')).map((file) => ({ ...file, to: path.join(to, file.to) })));
  }
  return out;
}

async function copyAll(files, target, { onProgress = () => {}, signal } = {}) {
  const total = files.reduce((sum, file) => sum + file.size, 0);
  await fs.promises.mkdir(target, { recursive: true });
  const { bavail, bsize } = await fs.promises.statfs(target);
  if (bavail * bsize < total) throw new UserError('There is not enough free space for a copy of this world.');
  let done = 0;
  for (const file of files) {
    if (signal?.aborted) throw new UserError('Cancelled.');
    const to = path.join(target, file.to);
    await fs.promises.mkdir(path.dirname(to), { recursive: true });
    await fs.promises.copyFile(file.from, to);
    done += file.size;
    onProgress(done, total);
  }
}

/** A copy of the world in `target`: the first world of a new server, or one that waits to be put in place. */
async function copy(world, target, options) {
  await copyAll(await sources(world), target, options);
}

/** Where the made world `cubora_<id>` keeps the files of its three parts, or null when it is not made yet. */
function places(serverDir, level, id) {
  const name = `cubora_${id}`;
  if (exists(serverDir, name)) {
    return { folder: path.join(serverDir, name), sides: SIDES.map(([suffix, dim]) => path.join(serverDir, name + suffix, dim)) };
  }
  const dimensions = path.join(serverDir, level, 'dimensions', 'minecraft');
  if (!exists(dimensions, name)) return null;
  return { folder: path.join(dimensions, name), sides: SIDES.map(([suffix]) => path.join(dimensions, name + suffix)), deep: true };
}

/**
 * Puts the map of `world` into the made world `id` while the server is off. What was there goes to `aside`. False when
 * the world is not made yet.
 */
async function swapIn(world, serverDir, level, id, aside) {
  const target = places(serverDir, level, id);
  if (!target) return false;
  const move = async (from, into, names) => {
    for (const name of names) {
      const source = path.join(from, name);
      if (!fs.existsSync(source)) continue;
      const to = path.join(into, name);
      if (fs.existsSync(to)) {
        const kept = path.join(aside, path.relative(serverDir, to));
        await fs.promises.mkdir(path.dirname(kept), { recursive: true });
        await fs.promises.rm(kept, { recursive: true, force: true });
        await fs.promises.rename(to, kept);
      }
      await fs.promises.mkdir(into, { recursive: true });
      await fs.promises.cp(source, to, { recursive: true });
    }
  };
  await move(overworld(world), target.folder, MAP);
  // The spawn and the seed are in level.dat; newer Minecraft keeps one for the whole server, which stays.
  if (!target.deep) await move(world, target.folder, ['level.dat']);
  for (const [i, [suffix, dim, deep]] of SIDES.entries()) {
    const from = [path.join(world, dim), path.join(`${world}${suffix}`, dim), path.join(world, 'dimensions', 'minecraft', deep)]
      .find((one) => exists(one, 'region'));
    if (from) await move(from, target.sides[i], MAP);
  }
  return true;
}

module.exports = { copy, inspect, places, swapIn };
