'use strict';

const fs = require('node:fs');
const path = require('node:path');
const oldName = require('./old-name');
const { UserError } = require('./net');
const { run, TAR } = require('./run');

const ID = /^\d{4}-\d{2}-\d{2}_\d{2}-\d{2}-\d{2}(-\d+)?$/;
const KEEP_AUTOMATIC = 5;
/** Paper downloads or writes these again by itself. */
const SKIP = new Set(['libraries', 'versions', 'cache', 'logs', 'crash-reports', 'debug', 'old-worlds']);
const DATABASE = path.join('plugins', 'Cubora', 'cubora.db');
/** What the database is called in a backup that was made while the server was on. */
const LIVE_COPY = 'cubora-live-copy.db';

const isPaperJar = (name) => /^paper-.*\.jar$/.test(name);

/** What a server is complete without: downloads, logs, and the copies Cubora makes itself. */
function isLeftOut(inner) {
  const parts = inner.split(path.sep);
  return parts.length === 1 ? SKIP.has(inner) || isPaperJar(inner) : oldName.renamed(inner) === path.join('plugins', 'Cubora', 'backups');
}

/** Cubora's database while the server uses it. */
function copyDatabase(database, copy) {
  const { DatabaseSync } = require('node:sqlite');
  const db = new DatabaseSync(database, { readOnly: true });
  try {
    db.prepare('VACUUM INTO ?').run(copy);
  } finally {
    db.close();
  }
}

function stamp(date = new Date()) {
  const two = (n) => String(n).padStart(2, '0');
  return `${date.getFullYear()}-${two(date.getMonth() + 1)}-${two(date.getDate())}_${two(date.getHours())}-${two(date.getMinutes())}-${two(date.getSeconds())}`;
}

function list(backupDir) {
  let names;
  try {
    names = fs.readdirSync(backupDir);
  } catch {
    return [];
  }
  return names.filter((name) => name.endsWith('.json') && ID.test(name.slice(0, -5))).flatMap((name) => {
    try {
      const info = JSON.parse(fs.readFileSync(path.join(backupDir, name), 'utf8'));
      const id = name.slice(0, -5);
      return [{ ...info, id, size: fs.statSync(path.join(backupDir, `${id}.tar.gz`)).size }];
    } catch {
      return [];
    }
  }).sort((a, b) => b.created - a.created);
}

function archiveOf(backupDir, id) {
  if (!ID.test(id)) throw new UserError('Unknown backup.');
  return path.join(backupDir, `${id}.tar.gz`);
}

/**
 * Packs worlds, plugins and settings. `live` means the server is running: the caller has switched world saving off, and
 * Cubora's database is copied through SQLite, because its files change at any moment.
 */
async function create(serverDir, backupDir, { kind, paper, plugin, live = false }) {
  await fs.promises.mkdir(backupDir, { recursive: true });
  let id = stamp();
  for (let i = 2; fs.existsSync(archiveOf(backupDir, id)); i++) id = `${stamp()}-${i}`;
  const archive = archiveOf(backupDir, id);
  const part = `${archive}.part`;
  const staging = path.join(backupDir, `${id}.tmp`);
  const names = (await fs.promises.readdir(serverDir)).filter((name) => !SKIP.has(name) && !isPaperJar(name));
  if (!names.length) throw new UserError('There is nothing to back up yet.');
  // session.lock is held open by a running server and is worthless in a backup.
  const args = ['-czf', part, '--exclude=session.lock'];
  try {
    const database = path.join(serverDir, DATABASE);
    if (live && fs.existsSync(database)) {
      const copy = path.join(staging, DATABASE);
      await fs.promises.mkdir(path.dirname(copy), { recursive: true });
      copyDatabase(database, copy);
      // Exclusions also hit the staging copy, so it travels under its own name and is put in place by restore().
      await fs.promises.rename(copy, path.join(staging, LIVE_COPY));
      args.push('--exclude=cubora.db', '--exclude=cubora.db-wal', '--exclude=cubora.db-shm', '-C', staging, LIVE_COPY);
    }
    args.push('-C', serverDir, ...names.map((name) => `./${name}`));
    try {
      await run(TAR, args);
    } catch (error) {
      // GNU tar ends with 1 when a log or cache grew while it was read; everything is still in the archive.
      if (!(live && error.code === 1 && process.platform === 'linux')) throw error;
    }
    await run(TAR, ['-tzf', part]); // reads it all once: a damaged archive fails here, not on the day it is needed
    await fs.promises.rename(part, archive);
    await fs.promises.writeFile(path.join(backupDir, `${id}.json`), JSON.stringify({ created: Date.now(), kind, paper, plugin }, null, 2));
  } catch (error) {
    if (/ENOSPC|No space left/i.test(`${error.message}${error.stderr}`)) throw new UserError('The disk is full, so no backup was made.');
    throw new UserError(live
      ? 'The backup could not be made while the server is running. Stop the server and try again.'
      : 'The backup could not be made. Check the free disk space and that no other program uses the server folder.', { cause: error });
  } finally {
    await fs.promises.rm(part, { force: true });
    await fs.promises.rm(staging, { recursive: true, force: true });
  }
  if (kind === 'automatic') {
    for (const old of list(backupDir).filter((one) => one.kind === 'automatic').slice(KEEP_AUTOMATIC)) await remove(backupDir, old.id);
  }
  return id;
}

async function remove(backupDir, id) {
  await fs.promises.rm(archiveOf(backupDir, id), { force: true });
  await fs.promises.rm(path.join(backupDir, `${id}.json`), { force: true });
}

/**
 * Puts another state of the server in place: `fill` gets an empty folder to make it in. What was there before is kept
 * beside it; the path of that is returned.
 */
async function swapIn(serverDir, fill) {
  const fresh = `${serverDir}.restoring`;
  await fs.promises.rm(fresh, { recursive: true, force: true });
  await fs.promises.mkdir(fresh, { recursive: true });
  try {
    await fill(fresh);
    const aside = `${serverDir}-before-restore-${stamp()}`;
    await fs.promises.rename(serverDir, aside);
    try {
      await fs.promises.rename(fresh, serverDir);
    } catch (error) {
      await fs.promises.rename(aside, serverDir);
      throw error;
    }
    // Downloads that are not in a copy move over, so they need not be fetched again.
    const keep = (await fs.promises.readdir(aside)).filter(isLeftOut);
    for (const name of keep) await fs.promises.rename(path.join(aside, name), path.join(serverDir, name)).catch(() => {});
    await fs.promises.rename(path.join(oldName.dataFolder(aside), 'backups'), path.join(oldName.dataFolder(serverDir), 'backups')).catch(() => {});
    return aside;
  } finally {
    await fs.promises.rm(fresh, { recursive: true, force: true });
  }
}

async function restore(serverDir, backupDir, id) {
  const archive = archiveOf(backupDir, id);
  try {
    return await swapIn(serverDir, async (fresh) => {
      await run(TAR, ['-xzf', archive, '-C', fresh]);
      for (const [name, database] of [[LIVE_COPY, DATABASE], [oldName.LIVE_COPY, oldName.DATABASE]]) {
        const copy = path.join(fresh, name);
        if (!fs.existsSync(copy)) continue;
        await fs.promises.mkdir(path.dirname(path.join(fresh, database)), { recursive: true });
        await fs.promises.rename(copy, path.join(fresh, database));
      }
    });
  } catch (error) {
    throw new UserError('The backup could not be put back. Your server is as it was.', { cause: error });
  }
}

module.exports = { DATABASE, SKIP, archiveOf, copyDatabase, create, isLeftOut, list, remove, restore, stamp, swapIn };
