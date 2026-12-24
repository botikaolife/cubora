'use strict';

/**
 * Cubora had another name up to 1.0.0-beta.2. Everything the launcher still knows about that name is in this file, so
 * that servers, backups and settings from then go on working. Inside a server's folder the plugin itself does the
 * renaming, at its first start (OldName in the plugin); until then the launcher finds things under either name.
 */

const fs = require('node:fs');
const path = require('node:path');

const APP = 'MineCord Launcher';
const DATA = path.join('plugins', 'Minecord');
const JAR = path.join('plugins', 'minecord.jar');
/** The database in a backup that was made while the server was on. */
const LIVE_COPY = 'minecord-live-copy.db';
const DATABASE = path.join(DATA, 'minecord.db');
const IS_JAR = /^(original-)?minecord.*\.jar$/i;
const NEW_DATA = path.join('plugins', 'Cubora');

/** The folder with Cubora's data in a server's folder. */
function dataFolder(serverDir) {
  const now = path.join(serverDir, NEW_DATA);
  const before = path.join(serverDir, DATA);
  return !fs.existsSync(now) && fs.existsSync(before) ? before : now;
}

/** A path inside a server's folder as it is called now. */
function renamed(inner) {
  return inner === DATA || inner.startsWith(DATA + path.sep) ? NEW_DATA + inner.slice(DATA.length) : inner;
}

/**
 * The folder with the launcher's own settings. Moves the one from before, unless a launcher with the old name may still
 * be using it: then it stays in use for this time, and is moved at another start.
 */
function settingsFolder(appData, now) {
  const before = path.join(appData, APP);
  const used = (folder) => fs.existsSync(path.join(folder, 'launcher.json'));
  if (used(now) || !used(before)) return now;
  try {
    fs.lstatSync(path.join(before, 'SingletonLock')); // Linux and macOS; Windows refuses the move by itself
    return before;
  } catch { /* nobody is using it */ }
  try {
    fs.rmSync(now, { recursive: true, force: true }); // at most what the system put there: it has no launcher.json
    fs.renameSync(before, now);
    return now;
  } catch {
    return before;
  }
}

module.exports = { DATABASE, IS_JAR, JAR, LIVE_COPY, dataFolder, renamed, settingsFolder };
