'use strict';

/**
 * The small desktop widget: what it shows, and the widget wallpapers for Wallpaper Engine and Lively.
 * A wallpaper can't ask the launcher anything, so the launcher writes status.js into the wallpaper's own folder
 * and the page reads it again every few seconds. No port is opened for this.
 */

const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const properties = require('./properties');
const stats = require('./stats');
const { lanAddresses } = require('./game-server');
const { run } = require('./run');
const { UserError } = require('./net');

const SOURCE = path.join(__dirname, '..', '..', 'widget');
const FOLDER = 'cubora-widget';
const NAMES = { engine: 'Wallpaper Engine', lively: 'Lively' };

/** The server the widget is about: the open one if it is on, else another that is on, else the open or first one. */
function choose(launcher) {
  const on = (server) => server && server.server.state !== 'stopped';
  if (on(launcher.opened)) return launcher.opened;
  const all = launcher.installed();
  return all.find(on) || launcher.opened || all[0] || null;
}

/** What the widget shows. Nothing secret is in here. */
async function status(launcher, now = Date.now()) {
  const server = choose(launcher);
  if (!server) return { updated: now, name: null, state: 'stopped', players: [], max: null, memory: null, address: null };
  const { state, pid } = server.server;
  const port = server.port();
  const host = lanAddresses()[0] || 'localhost';
  const used = state === 'running' && pid ? await stats.usage(pid) : null;
  return {
    updated: now,
    name: server.store.data.name,
    state,
    players: [...server.server.players.values()].map((player) => player.name),
    max: Number(properties.read(server.file('server.properties'))['max-players']) || null,
    memory: used?.memory ?? null,
    address: port === 25565 ? host : `${host}:${port}`,
  };
}

const exists = (file) => fs.existsSync(file);

function readJson(file) {
  try {
    return JSON.parse(fs.readFileSync(file, 'utf8').replace(/^\uFEFF/, ''));
  } catch {
    return {};
  }
}

/** Where Steam is, asked from the registry when it is not in its usual place. */
async function steamFolders(env) {
  const found = [path.join(env['ProgramFiles(x86)'] || 'C:\\Program Files (x86)', 'Steam')];
  try {
    const reg = path.join(env.SystemRoot || 'C:\\Windows', 'System32', 'reg.exe');
    const { stdout } = await run(reg, ['query', 'HKCU\\Software\\Valve\\Steam', '/v', 'SteamPath'], { timeout: 10_000 });
    const match = /SteamPath\s+REG_SZ\s+(.+)/.exec(stdout);
    if (match) found.unshift(path.normalize(match[1].trim()));
  } catch { /* no Steam, or it did not say */ }
  return found;
}

/** Wallpaper Engine keeps your own wallpapers inside its program folder, in whichever Steam library it is in. */
function engineFolder(steams) {
  for (const steam of steams) {
    let libraries = [steam];
    try {
      const list = fs.readFileSync(path.join(steam, 'steamapps', 'libraryfolders.vdf'), 'utf8');
      libraries = [...libraries, ...[...list.matchAll(/"path"\s+"([^"]+)"/g)].map((match) => match[1].replace(/\\\\/g, '\\'))];
    } catch { /* one library only */ }
    for (const library of libraries) {
      const projects = path.join(library, 'steamapps', 'common', 'wallpaper_engine', 'projects', 'myprojects');
      if (exists(path.dirname(projects))) return projects;
    }
  }
  return null;
}

/** Lively's library, from its installer version or the one from the Microsoft Store. The user can have moved it. */
function livelyFolder(local) {
  if (!local) return null;
  const homes = [path.join(local, 'Lively Wallpaper')];
  try {
    for (const name of fs.readdirSync(path.join(local, 'Packages'))) {
      if (/LivelyWallpaper/i.test(name)) homes.push(path.join(local, 'Packages', name, 'LocalCache', 'Local', 'Lively Wallpaper'));
    }
  } catch { /* no Store apps */ }
  for (const home of homes) {
    const moved = readJson(path.join(home, 'Settings.json')).WallpaperDir;
    for (const library of [moved, path.join(home, 'Library')]) {
      if (typeof library === 'string' && exists(path.join(library, 'wallpapers'))) return path.join(library, 'wallpapers');
    }
  }
  return null;
}

/** For each program, the folder a wallpaper goes into, or null when it is not on this computer. */
async function findPrograms({ platform = process.platform, env = process.env, steams } = {}) {
  if (platform !== 'win32') return { engine: null, lively: null };
  return { engine: engineFolder(steams || await steamFolders(env)), lively: livelyFolder(env.LOCALAPPDATA) };
}

function replaceFile(file, content) {
  fs.writeFileSync(`${file}.tmp`, content);
  fs.renameSync(`${file}.tmp`, file);
}

function writeStatus(folder, value) {
  replaceFile(path.join(folder, 'status.js'), `window.cuboraStatus = ${JSON.stringify(value)};\n`);
}

/** Puts the widget wallpaper into a program's folder of wallpapers, and gives back where it now is. */
function install(kind, parent) {
  if (!Object.hasOwn(NAMES, kind)) throw new UserError('Unknown wallpaper program.');
  if (!parent) throw new UserError(`${NAMES[kind]} was not found on this computer.`);
  const folder = path.join(parent, FOLDER);
  fs.mkdirSync(folder, { recursive: true });
  for (const name of ['widget.css', 'widget.js', 'icon.png']) {
    const from = name === 'icon.png' ? path.join(SOURCE, '..', 'renderer', name) : path.join(SOURCE, name);
    fs.writeFileSync(path.join(folder, name), fs.readFileSync(from));
  }
  // The window's security rule is left out: it does not work the same way inside the wallpaper programs.
  const page = fs.readFileSync(path.join(SOURCE, 'index.html'), 'utf8').replace(/^.*Content-Security-Policy.*\n/m, '').replace('<body>', '<body class="wallpaper">');
  fs.writeFileSync(path.join(folder, 'index.html'), page);
  const about = kind === 'engine'
    ? ['project.json', { title: 'Cubora widget', type: 'web', file: 'index.html', preview: 'icon.png', general: { properties: {} } }]
    : ['LivelyInfo.json', { Title: 'Cubora widget', Desc: 'Your Cubora server on the desktop.', Author: 'Cubora', License: 'AGPL-3.0-or-later', Type: 'web', FileName: 'index.html', Thumbnail: 'icon.png', Preview: 'icon.png' }];
  fs.writeFileSync(path.join(folder, about[0]), JSON.stringify(about[1], null, 2));
  return folder;
}

/** Takes away a wallpaper this launcher made. Anything that does not look like one is left alone. */
function remove(folder) {
  if (folder && path.basename(folder) === FOLDER) fs.rmSync(folder, { recursive: true, force: true });
}

module.exports = { FOLDER, NAMES, choose, findPrograms, install, remove, status, writeStatus };
