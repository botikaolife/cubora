'use strict';

/** Brings in a server that was made elsewhere: looks at its folder, then copies it. The original is never changed. */

const fs = require('node:fs');
const path = require('node:path');
const nbt = require('./nbt');
const oldName = require('./old-name');
const properties = require('./properties');
const { SKIP } = require('./backups');
const { UserError } = require('./net');

const VERSION = /^\d+(\.\d+)+$/;
const isCuboraJar = (name) => /^(original-)?cubora.*\.jar$/i.test(name) || oldName.IS_JAR.test(name);

const names = (folder) => fs.promises.readdir(folder).catch(() => []);
const exists = (...parts) => fs.existsSync(path.join(...parts));

/** Which Minecraft last wrote this world, or null. */
async function worldVersion(folder) {
  try {
    const name = nbt.read(await fs.promises.readFile(path.join(folder, 'level.dat'))).Data?.Version?.Name;
    return VERSION.test(name) ? name : null;
  } catch {
    return null;
  }
}

/** Paper notes in version_history.json what ran last, for example "1.21.11-69-abc (MC: 1.21.11)". */
async function paperVersion(folder) {
  try {
    const { currentVersion } = JSON.parse(await fs.promises.readFile(path.join(folder, 'version_history.json'), 'utf8'));
    return /\(MC: (\d+(?:\.\d+)+)\)/.exec(currentVersion)?.[1] || null;
  } catch {
    return null;
  }
}

/** The files a copy would hold, as { from, to, size }. `skip` tells which ones, by their place in the folder, it does not. */
async function files(folder, skip = skipped) {
  const out = [];
  const seen = new Set();
  const walk = async (from, to) => {
    const real = await fs.promises.realpath(from);
    if (seen.has(real)) return; // a link that leads back to itself
    seen.add(real);
    for (const name of await fs.promises.readdir(from)) {
      const inner = path.join(to, name);
      if (skip(inner)) continue;
      const source = path.join(from, name);
      const stat = await fs.promises.stat(source).catch(() => null); // null: a broken link
      if (stat?.isDirectory()) await walk(source, inner);
      else if (stat?.isFile()) out.push({ from: source, to: inner, size: stat.size });
    }
  };
  await walk(folder, '');
  return out;
}

function skipped(inner) {
  const parts = inner.split(path.sep);
  const name = parts.at(-1);
  if (name === 'session.lock') return true;
  if (parts.length === 1) return SKIP.has(name) || /\.jar$/i.test(name); // the server program is downloaded fresh
  // Paper makes this folder again, and the launcher places its own Cubora.
  return parts.length === 2 && parts[0] === 'plugins' && (name === '.paper-remapped' || isCuboraJar(name));
}

/** Tells what is in a folder. Throws when it is not a server. */
async function inspect(chosen) {
  if (typeof chosen !== 'string' || !path.isAbsolute(chosen)) throw new UserError('Choose the folder of your server.');
  // The folder of another Cubora Launcher has the server one level deeper.
  const folder = !exists(chosen, 'server.properties') && exists(chosen, 'server', 'server.properties') ? path.join(chosen, 'server') : chosen;
  const inside = await names(folder);
  if (inside.includes('level.dat')) throw new UserError('This is a single world. Choose the folder of the whole server, the one with the file server.properties in it.');
  const worlds = inside.filter((name) => exists(folder, name, 'level.dat'));
  if (!inside.includes('server.properties')) throw new UserError('This is not the folder of a Minecraft server. It must be the one with the file server.properties in it.');
  const values = properties.read(path.join(folder, 'server.properties'));
  const main = values['level-name'] || 'world';
  const version = (await worldVersion(path.join(folder, main))) || (await paperVersion(folder))
    || inside.map((name) => /^[a-z]+-(\d+(?:\.\d+)+)(?:-\d+)?\.jar$/i.exec(name)?.[1]).find(Boolean) || null;
  const jars = (await names(path.join(folder, 'plugins'))).filter((name) => /\.jar$/i.test(name) && !isCuboraJar(name));
  const mods = (await names(path.join(folder, 'mods'))).filter((name) => /\.jar$/i.test(name));
  return {
    folder, version, worlds,
    motd: values.motd || '',
    plugins: jars.map((name) => name.replace(/\.jar$/i, '')).sort((a, b) => a.localeCompare(b)),
    mods: mods.length,
    hasCubora: exists(folder, 'plugins', 'Cubora', 'cubora.db') || exists(folder, oldName.DATABASE),
    size: (await files(folder)).reduce((sum, file) => sum + file.size, 0),
  };
}

const isInside = (inner, outer) => {
  const way = path.relative(outer, inner);
  return way === '' || (!way.startsWith('..') && !path.isAbsolute(way));
};

function checkTarget(from, root) {
  if (isInside(root, from) || isInside(from, path.join(root, 'server'))) throw new UserError('Choose a new folder for the copy, outside of the old server.');
}

async function copy(from, serverDir, { onProgress = () => {}, signal } = {}) {
  const { folder, size: total } = await inspect(from);
  const { bavail, bsize } = await fs.promises.statfs(serverDir);
  if (bavail * bsize < total) throw new UserError('There is not enough free space for a copy of this server. Choose a folder on another drive.');
  let done = 0;
  for (const file of await files(folder)) {
    if (signal?.aborted) throw new UserError('Cancelled.');
    const target = path.join(serverDir, file.to);
    try {
      await fs.promises.mkdir(path.dirname(target), { recursive: true });
      await fs.promises.copyFile(file.from, target);
    } catch (error) {
      if (error.code === 'ENOSPC') throw new UserError('The disk is full. Free some space and try again.');
      throw new UserError(`${file.to} could not be copied. Make sure that the old server is off, then try again.`, { cause: error });
    }
    done += file.size;
    onProgress(done, total);
  }
}

module.exports = { checkTarget, copy, files, inspect, worldVersion };
