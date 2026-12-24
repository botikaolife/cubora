'use strict';

/**
 * The plugins of one server: what is in its plugins folder, and adding, switching off and removing them. A switched
 * off plugin keeps its file under another ending, which Paper does not load. Settings and data always stay.
 */

const fs = require('node:fs');
const path = require('node:path');
const oldName = require('./old-name');
const paper = require('./paper');
const { UserError } = require('./net');
const { withZip } = require('./zip');

const OFF = '.off';
const OURS = /^cubora$/i;

const unquote = (text) => text.trim().replace(/^(["'])(.*)\1$/, '$2');

/** The few lines of plugin.yml the launcher needs. */
function describe(yml) {
  const value = (key) => {
    const found = new RegExp(`^${key}[ \\t]*:[ \\t]*([^\\r\\n#]*)`, 'm').exec(yml)?.[1];
    return found ? unquote(found) : '';
  };
  const inline = /^depend[ \t]*:[ \t]*\[([^\]]*)\]/m.exec(yml)?.[1];
  const block = /^depend[ \t]*:[ \t]*\r?\n((?:[ \t]*-[^\r\n]*\r?\n?)+)/m.exec(yml)?.[1];
  const depend = (inline ? inline.split(',') : block ? block.split('\n').map((line) => line.replace(/^\s*-/, '')) : [])
    .map(unquote).filter(Boolean);
  return { name: value('name'), version: value('version'), api: value('api-version'), depend };
}

/** What a jar says about itself. Throws with words for the user when it is not a Paper plugin. */
function inspect(file) {
  let found;
  try {
    found = withZip(file, (entry) => ({ yml: entry('paper-plugin.yml') ?? entry('plugin.yml'), mod: entry('fabric.mod.json') ?? entry('META-INF/mods.toml') ?? entry('META-INF/neoforge.mods.toml') }));
  } catch (error) {
    throw new UserError(`${path.basename(file)} is damaged or not a plugin file.`, { cause: error });
  }
  const info = found.yml && describe(found.yml);
  if (!info?.name) {
    throw new UserError(found.mod
      ? `${path.basename(file)} is a mod, not a plugin. Mods go into each player's own Minecraft; this server takes plugins.`
      : `${path.basename(file)} is not a plugin for Paper.`);
  }
  return info;
}

/** The plugin is made for a newer Minecraft than this server runs. */
const tooNew = (info, minecraft) => /^\d+(\.\d+)+$/.test(info.api) && paper.compareVersions(info.api, minecraft) > 0;

function list(folder, minecraft) {
  let names;
  try {
    names = fs.readdirSync(folder);
  } catch {
    return [];
  }
  const found = names.filter((name) => /\.jar(\.off)?$/i.test(name)).map((file) => {
    const one = { file, on: !file.endsWith(OFF), name: file.replace(/\.jar(\.off)?$/i, ''), version: '', depend: [], problems: [] };
    try {
      const info = inspect(path.join(folder, file));
      Object.assign(one, { name: info.name, version: info.version, depend: info.depend });
      if (tooNew(info, minecraft)) one.problems.push(`Made for Minecraft ${info.api} or newer, this server has ${minecraft}.`);
    } catch (error) {
      one.problems.push(error.message);
    }
    one.cubora = OURS.test(one.name) || oldName.IS_JAR.test(one.file);
    return one;
  });
  const active = new Set(found.filter((one) => one.on).map((one) => one.name.toLowerCase()));
  for (const one of found) {
    const missing = one.on ? one.depend.filter((name) => !active.has(name.toLowerCase())) : [];
    if (missing.length) one.problems.push(`Needs ${missing.join(' and ')}, which is not installed or switched off.`);
  }
  return found.sort((a, b) => a.name.localeCompare(b.name));
}

/** The file of one plugin, only if it really is in the folder and is not Cubora itself. */
function pick(folder, minecraft, file) {
  const one = list(folder, minecraft).find((plugin) => plugin.file === file);
  if (!one) throw new UserError('Unknown plugin.');
  if (one.cubora) throw new UserError('Cubora itself can not be changed here.');
  return path.join(folder, one.file);
}

/**
 * Copies a plugin into the folder, in place of an older one of the same name. `running` servers hold their files, so
 * only new ones can be added then. Returns what was added, with a warning when it may not work.
 */
async function add(folder, source, { minecraft, running }) {
  if (!path.isAbsolute(source) || !/\.jar$/i.test(source)) throw new UserError('A plugin is a file that ends in .jar.');
  const info = inspect(source);
  if (OURS.test(info.name)) throw new UserError('Cubora is already installed. It is updated under Server settings, Updates.');
  await fs.promises.mkdir(folder, { recursive: true });
  const old = list(folder, minecraft).filter((one) => one.name.toLowerCase() === info.name.toLowerCase());
  const target = path.join(folder, path.basename(source));
  const taken = list(folder, minecraft).find((one) => one.file === path.basename(source) && !old.some((same) => same.file === one.file));
  if (taken) throw new UserError(`There is already a different plugin with the file name ${taken.file}. Rename the new file.`);
  if (running && (old.length || fs.existsSync(target))) throw new UserError(`${info.name} is already installed. Stop the server to replace it.`);
  await fs.promises.copyFile(source, `${target}.new`);
  for (const one of old) await fs.promises.rm(path.join(folder, one.file), { force: true });
  await fs.promises.rename(`${target}.new`, target);
  return { name: info.name, warning: tooNew(info, minecraft) ? `${info.name} is made for Minecraft ${info.api} or newer and may not work.` : null };
}

async function remove(folder, minecraft, file) {
  await fs.promises.rm(pick(folder, minecraft, file));
}

async function setOn(folder, minecraft, file, on) {
  const source = pick(folder, minecraft, file);
  const target = on ? source.replace(/\.off$/, '') : source.endsWith(OFF) ? source : `${source}${OFF}`;
  if (source === target) return;
  if (fs.existsSync(target)) throw new UserError('There is already a file with that name in the plugins folder.');
  await fs.promises.rename(source, target);
}

module.exports = { add, describe, inspect, list, remove, setOn };
