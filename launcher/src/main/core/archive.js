'use strict';

/**
 * A whole server as one zip file: for moving it to another computer or a hosting provider, and for friends who run it in
 * turns. Secrets of this computer stay out (see `cleaned`). Reads zip and tar.gz files made elsewhere too.
 */

const crypto = require('node:crypto');
const fs = require('node:fs');
const path = require('node:path');
const { Transform } = require('node:stream');
const { pipeline } = require('node:stream/promises');
const yauzl = require('yauzl');
const yazl = require('yazl');
const backups = require('./backups');
const bedrock = require('./bedrock');
const importing = require('./importing');
const oldName = require('./old-name');
const properties = require('./properties');
const { UserError } = require('./net');
const { run, TAR } = require('./run');

const CONFIG = path.join('plugins', 'Cubora', 'config.yml');
const TOKEN = /^(token[ \t]*:[ \t]*)(["']?)([^"'\s#]*)\2/m;
const NO_TOKEN = 'YOUR_BOT_TOKEN_HERE';
/** Passwords in server.properties for controlling the server from outside. */
const PASSWORDS = ['rcon.password', 'management-server-secret'];
const LINK = 0xa000;

function left(inner) {
  const parts = inner.split(path.sep);
  const name = parts.at(-1);
  if (name === 'session.lock' || inner === path.join('plugins', '.paper-remapped')) return true;
  // The EULA is agreed to by whoever runs the server next.
  return backups.isLeftOut(inner) || (parts.length === 1 && name === 'eula.txt');
}

/** The bot token in Cubora's config file, or null. The launcher itself never writes one there. */
function configToken(serverDir) {
  try {
    const token = TOKEN.exec(fs.readFileSync(path.join(oldName.dataFolder(serverDir), 'config.yml'), 'utf8'))?.[3];
    return token && token !== NO_TOKEN ? token : null;
  } catch {
    return null;
  }
}

/** The new text of a file that holds a secret, or null when it can go in as it is. */
function cleaned(inner, file) {
  if (oldName.renamed(inner) === CONFIG) return fs.readFileSync(file, 'utf8').replace(TOKEN, `$1"${NO_TOKEN}"`);
  if (inner === bedrock.CONFIG) return bedrock.withoutToken(fs.readFileSync(file, 'utf8'));
  if (inner !== 'server.properties') return null;
  const values = properties.read(file);
  const changes = Object.fromEntries(PASSWORDS.filter((key) => values[key]).map((key) => [key, '']));
  if (values['server-ip']) changes['server-ip'] = ''; // an address of this computer
  if (changes['rcon.password'] === '') changes['enable-rcon'] = 'false';
  return properties.change(fs.readFileSync(file, 'utf8'), changes);
}

/**
 * Writes `target`, which only ever holds a complete file. Returns its size and checksum. `live` means that the server
 * runs: the caller has switched world saving off, and Cubora's database is copied through SQLite.
 */
async function pack(serverDir, target, { live = false, onProgress = () => {}, signal } = {}) {
  const all = await importing.files(serverDir, left);
  if (!all.length) throw new UserError('There is nothing in this server yet.');
  const total = all.reduce((sum, file) => sum + file.size, 0);
  const part = `${target}.part`;
  const copy = `${target}.db`;
  const zip = new yazl.ZipFile();
  const hash = crypto.createHash('sha256');
  let done = 0;
  let size = 0;
  try {
    await fs.promises.mkdir(path.dirname(target), { recursive: true });
    for (const file of all) {
      let source = file.from;
      if (live && file.to.startsWith(backups.DATABASE)) {
        if (file.to !== backups.DATABASE) continue; // its journal is in the copy
        await fs.promises.rm(copy, { force: true });
        backups.copyDatabase(source, copy);
        source = copy;
      }
      const name = file.to.split(path.sep).join('/');
      const text = cleaned(file.to, source);
      if (text !== null) {
        zip.addBuffer(Buffer.from(text), name);
        continue;
      }
      const { mtime } = await fs.promises.stat(source);
      // Opened when it is its turn, and without a promised size: a log may grow meanwhile. Always compressed, because
      // some programs of hosting providers can not read stored files without a size.
      zip.addReadStreamLazy(name, { mtime, compressionLevel: 1, forceZip64Format: file.size > 0xf0000000 }, (ready) => {
        const stream = fs.createReadStream(source);
        stream.on('data', (chunk) => { done += chunk.length; onProgress(Math.min(done, total), total); });
        stream.pause(); // counting must not start the flow before the zip takes it
        ready(null, stream);
      });
    }
    zip.end();
    const count = new Transform({
      transform(chunk, _, next) {
        hash.update(chunk);
        size += chunk.length;
        next(null, chunk);
      },
    });
    await new Promise((resolve, reject) => {
      zip.on('error', reject);
      pipeline(zip.outputStream, count, fs.createWriteStream(part), { signal }).then(resolve, reject);
    });
    await fs.promises.rename(part, target);
    return { size, sha256: hash.digest('hex') };
  } catch (error) {
    if (signal?.aborted) throw new UserError('Cancelled.');
    if (error.code === 'ENOSPC') throw new UserError('The disk is full. Free some space and try again.');
    throw new UserError(`The server could not be put into one file. Make sure that no other program uses its folder, then try again.${error.path ? ` (${path.basename(error.path)})` : ''}`, { cause: error });
  } finally {
    await fs.promises.rm(part, { force: true });
    await fs.promises.rm(copy, { force: true });
  }
}

async function room(folder, needed) {
  const { bavail, bsize } = await fs.promises.statfs(folder);
  if (bavail * bsize < needed) throw new UserError('There is not enough free space to unpack this server.');
}

async function unzip(file, folder, { onProgress = () => {}, signal } = {}) {
  const zip = await yauzl.openPromise(file, { lazyEntries: true, autoClose: false });
  try {
    // yauzl refuses names that lead out of the folder, and files that are larger than they say.
    const entries = [];
    for await (const entry of zip.eachEntry()) {
      const link = ((entry.externalFileAttributes >>> 16) & 0xf000) === LINK;
      if (!link && !entry.fileName.endsWith('/') && !(process.platform === 'win32' && /[:*?"<>|]/.test(entry.fileName))) entries.push(entry);
    }
    const total = entries.reduce((sum, entry) => sum + entry.uncompressedSize, 0);
    await room(folder, total);
    let done = 0;
    for (const entry of entries) {
      const target = path.join(folder, entry.fileName);
      await fs.promises.mkdir(path.dirname(target), { recursive: true });
      await pipeline(await zip.openReadStreamPromise(entry), fs.createWriteStream(target), { signal });
      done += entry.uncompressedSize;
      onProgress(done, total);
    }
  } finally {
    zip.close();
  }
}

async function dropLinks(folder) {
  for (const entry of await fs.promises.readdir(folder, { withFileTypes: true })) {
    if (entry.isSymbolicLink()) await fs.promises.unlink(path.join(folder, entry.name));
    else if (entry.isDirectory()) await dropLinks(path.join(folder, entry.name));
  }
}

async function untar(file, folder, { signal } = {}) {
  await room(folder, (await fs.promises.stat(file)).size);
  await run(TAR, ['-xzf', file, '-C', folder], { signal });
  await dropLinks(folder);
}

/** Unpacks a zip or tar.gz into an empty folder. Links in it are left out, so nothing outside can be reached. */
async function unpack(file, folder, options = {}) {
  try {
    const start = Buffer.alloc(4);
    const handle = await fs.promises.open(file, 'r');
    try {
      await handle.read(start, 0, 4, 0);
    } finally {
      await handle.close();
    }
    await fs.promises.mkdir(folder, { recursive: true });
    if (start.toString('latin1', 0, 2) === 'PK') await unzip(file, folder, options);
    else if (start[0] === 0x1f && start[1] === 0x8b) await untar(file, folder, options);
    else throw new UserError('The launcher can open .zip and .tar.gz files. Unpack this one yourself, then choose its folder.');
  } catch (error) {
    if (options.signal?.aborted) throw new UserError('Cancelled.');
    if (error instanceof UserError) throw error;
    if (error.code === 'ENOSPC') throw new UserError('The disk is full. Free some space and try again.');
    throw new UserError('This file is damaged or not complete. Download it again.', { cause: error });
  }
}

/** The folder with server.properties in it: downloads often have one or two folders around it. */
async function findServer(folder, depth = 2) {
  const inside = await fs.promises.readdir(folder, { withFileTypes: true });
  if (inside.some((entry) => entry.name === 'server.properties')) return folder;
  for (const entry of depth ? inside.filter((one) => one.isDirectory()) : []) {
    const found = await findServer(path.join(folder, entry.name), depth - 1);
    if (found) return found;
  }
  return null;
}

module.exports = { configToken, findServer, pack, unpack };
