'use strict';

/**
 * A shared server on Google Drive. It is always one file, because a friend's launcher can only reach what that friend
 * picked on Google's page. The file is the newest world; the state is in its description. Google keeps earlier versions
 * of a file, and the state names one of them, so a world that is just being sent never gets in the way of the last good one.
 */

const fs = require('node:fs');
const sources = require('./sources');
const { UserError, download } = require('./net');

const CHUNK = 16 * 1024 * 1024; // Google wants multiples of 256 KB
const TRIES = 5;
const EMAIL = /^[^\s@,;<>"]+@[^\s@,;<>"]+\.[^\s@,;<>"]+$/;

const ID = /^[\w-]{10,}$/;
/** Its own kind of file, so that Google's page can show a friend nothing but Cubora servers. */
const TYPE = 'application/vnd.cubora.server';
const DOWNLOAD = 'https://github.com/botikaolife/cubora/releases';

class Drive {
  /** @param file the id of the file on Google Drive */
  constructor(file, google) {
    if (typeof file !== 'string' || !ID.test(file)) throw new UserError('Unknown shared place.');
    Object.assign(this, { file, google, settleMs: 4000 });
  }

  async read() {
    const { description, trashed } = await (await this.google.call(`${sources.drive}/files/${this.file}?fields=description,trashed`)).json();
    if (trashed) throw new UserError('This shared server was deleted from Google Drive. Its owner can bring it back from the bin there.');
    if (!description) return null; // nothing was sent yet
    try {
      return JSON.parse(description);
    } catch (error) {
      throw new UserError('What is in the shared place is damaged.', { cause: error });
    }
  }

  async write(state) {
    await this.google.call(`${sources.drive}/files/${this.file}`, { method: 'PATCH', json: { description: JSON.stringify(state) } });
  }

  async put(file, _, { sha256 = null, onProgress = () => {}, signal } = {}) {
    let ref;
    const { size } = await fs.promises.stat(file);
    const start = await this.google.call(`${sources.driveUpload}/files/${this.file}?uploadType=resumable&fields=headRevisionId,sha256Checksum`, {
      method: 'PATCH', json: {}, headers: { 'X-Upload-Content-Type': TYPE, 'X-Upload-Content-Length': String(size) },
    });
    const session = start.headers.get('location');
    const handle = await fs.promises.open(file, 'r');
    try {
      let at = 0;
      let failed = 0;
      for (;;) {
        if (signal?.aborted) throw new UserError('Cancelled.');
        const buffer = Buffer.alloc(Math.min(CHUNK, size - at));
        await handle.read(buffer, 0, buffer.length, at);
        let response;
        try {
          // After a problem, an empty request asks how much has arrived.
          response = await this.google.call(session, {
            method: 'PUT', raw: true, signal: AbortSignal.any([AbortSignal.timeout(10 * 60_000), ...(signal ? [signal] : [])]),
            ...(failed ? { headers: { 'Content-Range': `bytes */${size}` } } : { body: buffer, headers: { 'Content-Range': `bytes ${at}-${at + buffer.length - 1}/${size}` } }),
          });
        } catch (error) {
          if (signal?.aborted || ++failed > TRIES) throw error;
          await new Promise((resolve) => { setTimeout(resolve, 1000 * 2 ** failed); });
          continue;
        }
        if (response.ok) {
          const arrived = await response.json();
          // The state still names the last good world, so a broken one only takes up space.
          if (sha256 && arrived.sha256Checksum && arrived.sha256Checksum !== sha256) throw new UserError('The world did not arrive on Google Drive in one piece.');
          ref = arrived.headRevisionId;
          break;
        }
        if (response.status === 308) {
          at = Number(/-(\d+)$/.exec(response.headers.get('range') || '')?.[1] ?? -1) + 1;
          failed = 0;
          onProgress(at, size);
        } else if (response.status < 500 || ++failed > TRIES) {
          const reason = (await response.json().catch(() => ({}))).error?.errors?.[0]?.reason;
          throw new UserError(reason === 'storageQuotaExceeded' ? 'The Google Drive of whoever shared this server is full.' : `Google Drive did not take the world (${reason || response.status}).`);
        } else await new Promise((resolve) => { setTimeout(resolve, 1000 * 2 ** failed); });
      }
      onProgress(size, size);
    } finally {
      await handle.close();
    }
    await this.dropOld();
    return ref;
  }

  /**
   * Google keeps old versions of a file for a month, and they fill the Drive. The one the state still names stays, and
   * everything after it: that can be a world another computer has just sent and not named yet.
   */
  async dropOld() {
    try {
      const named = (await this.read())?.world.ref;
      const { revisions } = await (await this.google.call(`${this.versions}?fields=revisions(id,modifiedTime)&pageSize=200`)).json();
      const since = Date.parse(revisions.find((one) => one.id === named)?.modifiedTime);
      for (const { id, modifiedTime } of revisions) if (Date.parse(modifiedTime) < since) await this.google.call(`${this.versions}/${id}`, { method: 'DELETE' });
    } catch { /* only costs space */ }
  }

  get versions() {
    return `${sources.drive}/files/${this.file}/revisions`;
  }

  async get(world, file, options) {
    if (!/^[\w-]+$/.test(world.ref)) throw new UserError('What is in the shared place is damaged.');
    for (let again = 1; ; again--) {
      try {
        return await download(`${this.versions}/${world.ref}?alt=media`, file, { sha256: world.sha256, size: world.size, headers: await this.google.header(), ...options });
      } catch (error) {
        if (!again || options?.signal?.aborted) throw error;
      }
    }
  }
}

/** Makes the file in the Drive of the signed in user. */
async function createPlace(google, name) {
  const { id } = await (await google.call(`${sources.drive}/files?fields=id`, { method: 'POST', json: { name: `${name} (Cubora server)`, mimeType: TYPE } })).json();
  return { kind: 'google', file: id, owner: true };
}

/** For a place that never got a world. */
async function dropPlace(google, { file }) {
  await google.call(`${sources.drive}/files/${file}`, { method: 'DELETE' });
}

function cleanEmail(email) {
  const text = String(email).trim();
  if (!EMAIL.test(text)) throw new UserError('Enter the email address of your friend’s Google account.');
  return text;
}

/** Lets a friend read and change the file. Google writes them an email that says what to do. */
async function invite(google, { file }, email, { name, code }) {
  const message = `Run our Minecraft server "${name}" on your computer too. 1. Get the Cubora Launcher: ${DOWNLOAD} 2. In it choose "Something from a friend", then "Join with Google", and pick "${name}". (If it is not shown there, use this code: ${code})`;
  await google.call(`${sources.drive}/files/${file}/permissions?sendNotificationEmail=true&emailMessage=${encodeURIComponent(message)}`, {
    method: 'POST', json: { type: 'user', role: 'writer', emailAddress: cleanEmail(email) },
  });
}

async function people(google, { file }) {
  const { permissions } = await (await google.call(`${sources.drive}/files/${file}/permissions?fields=permissions(id,emailAddress,role)`)).json();
  return permissions.map(({ id, emailAddress, role }) => ({ id, email: emailAddress, owner: role === 'owner' }));
}

async function uninvite(google, { file }, id) {
  if (!/^\w+$/.test(id)) throw new UserError('Unknown person.');
  await google.call(`${sources.drive}/files/${file}/permissions/${id}`, { method: 'DELETE' });
}

module.exports = { Drive, ID, TYPE, cleanEmail, createPlace, dropPlace, invite, people, uninvite };
