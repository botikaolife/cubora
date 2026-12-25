'use strict';

/**
 * Deleting a server for good. The launcher puts every server into a folder of its own, as server/ and backups/ inside
 * the folder the user chose. Only those two are ever deleted, and only when everything says that they are this server's:
 * the chosen folder may hold other things, or be a place that matters.
 */

const fs = require('node:fs');
const path = require('node:path');
const { UserError } = require('./net');

const PARTS = ['server', 'backups'];
const WORD = 'delete';

const windows = process.platform === 'win32';
const plain = (folder) => (windows ? folder.toLowerCase() : folder);

/** Whether `inner` is `outer` or somewhere inside it. */
function inside(inner, outer) {
  const way = path.relative(plain(outer), plain(inner));
  return !way || (!way.startsWith('..') && !path.isAbsolute(way));
}

/** The real place behind links, or the path itself when nothing is there. */
function real(folder) {
  try {
    return fs.realpathSync.native(folder);
  } catch {
    return path.resolve(folder);
  }
}

function look(folder) {
  try {
    return fs.lstatSync(folder);
  } catch (error) {
    if (error.code === 'ENOENT') return null;
    throw error;
  }
}

/**
 * The folders that belong to this server and to nothing else, as real paths. Throws when there is any doubt.
 * @param {{ root: string, paper?: { jar?: string } }} data what the launcher knows about the server
 * @param {string[]} keep folders that must survive: the other servers, the launcher's own, shared ones, where it was copied from
 * @param {string} home the user's own folder
 */
function parts(data, keep, home) {
  const refuse = (why) => { throw new UserError(`${why} Nothing was deleted. You can delete the folder yourself: ${data.root}`); };
  if (typeof data.root !== 'string' || !path.isAbsolute(data.root)) throw new UserError('The folder of this server is not known.');
  if (!look(data.root)) return [];
  const root = real(data.root);
  if (root === path.parse(root).root || inside(real(home), root)) refuse('This server is right in a main folder of the computer, so the launcher does not touch it.');
  const found = [];
  for (const name of PARTS) {
    const folder = path.join(root, name);
    const one = look(folder);
    if (!one) continue;
    // A link would lead to a place that is somebody else's.
    if (one.isSymbolicLink() || !one.isDirectory() || plain(real(folder)) !== plain(folder)) refuse(`${name} is a link to another place.`);
    for (const other of keep.filter(Boolean).map(real)) {
      if (inside(other, folder) || inside(folder, other)) refuse('Something else is in the same folder, such as another server.');
    }
    found.push(folder);
  }
  // It has to look like the server that was set up here, not like something with the same name.
  const [server] = found;
  const ours = ['server.properties', 'eula.txt', data.paper?.jar].filter((name) => name && path.basename(name) === name);
  if (server && path.basename(server) === 'server' && !ours.some((name) => look(path.join(server, name))?.isFile())) refuse('There is no server in this folder any more.');
  return found;
}

/** What a folder takes up, without following links. What can not be read counts as nothing. */
async function sizeOf(folder) {
  let total = 0;
  let names;
  try {
    names = await fs.promises.readdir(folder, { withFileTypes: true });
  } catch {
    return 0;
  }
  for (const one of names) {
    const full = path.join(folder, one.name);
    if (one.isDirectory()) total += await sizeOf(full);
    else if (one.isFile()) total += (await fs.promises.stat(full).catch(() => ({ size: 0 }))).size;
  }
  return total;
}

/** Deletes what parts() gave. A folder that is in use stays whole: it is renamed first, which fails before anything is lost. */
async function erase(folders, root) {
  const moved = [];
  try {
    for (const folder of folders) {
      const aside = `${folder}.deleted-${Date.now()}`;
      await fs.promises.rename(folder, aside);
      moved.push([folder, aside]);
    }
  } catch (error) {
    for (const [folder, aside] of moved) await fs.promises.rename(aside, folder).catch(() => {});
    throw new UserError('A file of this server is still open in another program or window. Close it and try again. Nothing was deleted.', { cause: error });
  }
  const left = [];
  for (const [, aside] of moved) await fs.promises.rm(aside, { recursive: true, force: true, maxRetries: 5, retryDelay: 200 }).catch(() => left.push(aside));
  if (folders.length) await fs.promises.rmdir(real(root)).catch(() => {}); // only when nothing else is in it
  if (left.length) throw new UserError(`Some files could not be deleted. You can delete them yourself: ${left.join(', ')}`);
}

module.exports = { WORD, erase, parts, sizeOf };
