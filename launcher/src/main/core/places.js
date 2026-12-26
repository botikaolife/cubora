'use strict';

/**
 * Where friends who run one server in turns keep it. Every place offers the same few things:
 *   read()                  the state { format, name, turn, holder, world }, or null when nothing is there
 *   write(state)
 *   put(file, turn, opts)   stores a packed server and resolves with what `world.ref` should be
 *   get(world, file, opts)  resolves with the path of the packed server, checked; `file` is where a download may go
 *   settleMs                how long to wait before looking who was first, when two start at the same moment
 */

const fs = require('node:fs');
const path = require('node:path');
const { Transform } = require('node:stream');
const { pipeline } = require('node:stream/promises');
const { Drive } = require('./drive');
const { UserError, sha256 } = require('./net');

const STATE = 'cubora-shared.json';
const WORLD = /^world-(\d+)\.zip$/;
const KEEP = 2;

/** A folder all of them see: one that Google Drive, OneDrive, Dropbox or Syncthing keeps the same, or a network drive. */
class Folder {
  constructor(folder) {
    if (typeof folder !== 'string' || !path.isAbsolute(folder)) throw new UserError('Choose the shared folder.');
    this.folder = folder;
    this.settleMs = 5000;
  }

  async read() {
    if (!fs.existsSync(this.folder)) throw new UserError(`The shared folder ${this.folder} is not there. Check that its app, for example Google Drive, is running.`);
    try {
      return JSON.parse(await fs.promises.readFile(path.join(this.folder, STATE), 'utf8'));
    } catch (error) {
      if (error.code === 'ENOENT') return null;
      throw new UserError('The shared folder can not be read right now. It may still be syncing; try again in a minute.', { cause: error });
    }
  }

  async write(state) {
    const file = path.join(this.folder, STATE);
    try {
      await fs.promises.writeFile(`${file}.tmp`, JSON.stringify(state, null, 2));
      await fs.promises.rename(`${file}.tmp`, file);
    } catch (error) {
      throw new UserError('The launcher can not write to the shared folder. Your friend has to let you edit it, not only view it.', { cause: error });
    }
  }

  async put(file, turn, { onProgress = () => {}, signal } = {}) {
    const ref = `world-${turn}.zip`;
    const target = path.join(this.folder, ref);
    const { size } = await fs.promises.stat(file);
    let done = 0;
    onProgress(0, size);
    const count = new Transform({
      transform(chunk, _, next) {
        done += chunk.length;
        onProgress(done, size);
        next(null, chunk);
      },
    });
    try {
      await pipeline(fs.createReadStream(file), count, fs.createWriteStream(`${target}.part`), { signal });
      await fs.promises.rename(`${target}.part`, target);
    } catch (error) {
      await fs.promises.rm(`${target}.part`, { force: true }).catch(() => {});
      if (signal?.aborted) throw new UserError('Cancelled.');
      throw new UserError(error.code === 'ENOSPC' ? 'The shared folder is full.' : 'The world could not be put into the shared folder.', { cause: error });
    }
    for (const name of await fs.promises.readdir(this.folder)) {
      if (Number(WORLD.exec(name)?.[1] ?? turn) <= turn - KEEP) await fs.promises.rm(path.join(this.folder, name), { force: true }).catch(() => {});
    }
    return ref;
  }

  async get(world) {
    if (!WORLD.test(world.ref)) throw new UserError('The shared folder is damaged.');
    const file = path.join(this.folder, world.ref);
    if ((await sha256(file).catch(() => null)) !== world.sha256) {
      throw new UserError('The newest world has not arrived in the shared folder yet. Wait until its app has finished syncing, then try again.');
    }
    return file;
  }
}

/**
 * The folders on this computer that Google Drive, OneDrive or Dropbox already keep in step, so that sharing is one
 * click. Each app has its usual places; only those that exist are offered.
 */
function synced({ home, env = {}, platform, exists = fs.existsSync, list = (folder) => fs.readdirSync(folder) }) {
  const join = platform === 'win32' ? path.win32.join : path.posix.join;
  const drive = [join(home, 'Google Drive'), join(home, 'My Drive')];
  if (platform === 'win32') for (const letter of 'DEFGHIJKLMNOPQRSTUVWXYZ') drive.push(`${letter}:\\My Drive`);
  if (platform === 'darwin') {
    const cloud = join(home, 'Library', 'CloudStorage');
    try {
      for (const name of list(cloud)) if (name.startsWith('GoogleDrive-')) drive.push(join(cloud, name, 'My Drive'));
    } catch { /* no synced folders on this Mac */ }
  }
  return [['Google Drive', drive], ['OneDrive', [env.OneDrive, join(home, 'OneDrive')]], ['Dropbox', [join(home, 'Dropbox')]]]
    .map(([app, folders]) => ({ app, folder: folders.find((folder) => folder && exists(folder)) }))
    .filter((one) => one.folder);
}

/** @param google the signed in Google account, for places on Google Drive */
function open(place, google) {
  if (place?.kind === 'folder') return new Folder(place.folder);
  if (place?.kind === 'google') return new Drive(place.file, google);
  throw new UserError('Unknown shared place.');
}

module.exports = { Folder, STATE, open, synced };
