'use strict';

/**
 * A shared server on Google Drive. It is always one file, because a friend's launcher can only reach what that friend
 * picked on Google's page. The file is the newest world; the state is in its description. Google keeps earlier versions
 * of a file, and the state names one of them, so a world that is just being sent never gets in the way of the last good one.
 */

const fs = require('node:fs');
const { setTimeout: wait } = require('node:timers/promises');
const sources = require('./sources');
const { UserError, download } = require('./net');

const SMALLEST_PIECE = 256 * 1024; // Google wants multiples of this
const FIRST_PIECE = 4 * SMALLEST_PIECE;
const LARGEST_PIECE = 64 * SMALLEST_PIECE;
const QUICK_MS = 2000; // a piece that took less may be larger the next time
const SLOW_MS = 6000;
const PIECE_MS = 60_000;
const TRIES = 8;
const EMAIL = /^[^\s@,;<>"]+@[^\s@,;<>"]+\.[^\s@,;<>"]+$/;

const ID = /^[\w-]{10,}$/;
/** Its own kind of file, so that Google's page can show a friend nothing but Cubora servers. */
const TYPE = 'application/vnd.cubora.server';
const DOWNLOAD = 'https://github.com/botikaolife/cubora/releases';

class Drive {
  /** @param file the id of the file on Google Drive */
  constructor(file, google) {
    if (typeof file !== 'string' || !ID.test(file)) throw new UserError('Unknown shared place.');
    Object.assign(this, { file, google, settleMs: 4000, pieceMs: PIECE_MS, pauseMs: 1000 });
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

  /** Where the pieces of one file go. */
  async openUpload(size) {
    const start = await this.google.call(`${sources.driveUpload}/files/${this.file}?uploadType=resumable&fields=headRevisionId,sha256Checksum`, {
      method: 'PATCH', json: {}, headers: { 'X-Upload-Content-Type': TYPE, 'X-Upload-Content-Length': String(size) },
    });
    const session = start.headers.get('location');
    if (!session) throw new UserError('Google Drive did not take the world (no upload address). Try again in a few minutes.');
    return session;
  }

  /**
   * Sends the file in pieces. A piece grows and shrinks with the connection, so that each takes a few seconds: progress
   * is only known after a piece, and a piece that hangs is given up soon. It ends with an error when nothing at all
   * arrived for many tries in a row; as long as some of it arrives, it goes on.
   */
  async put(file, _, { sha256 = null, onProgress = () => {}, signal } = {}) {
    const { size } = await fs.promises.stat(file);
    onProgress(0, size); // or the progress of the packing stays there until the first piece has arrived
    let session = await this.openUpload(size);
    const handle = await fs.promises.open(file, 'r');
    let ref;
    try {
      let at = 0;
      let piece = FIRST_PIECE;
      let failed = 0; // tries in a row that brought nothing
      let ask = false; // after a problem, an empty request asks how much has arrived
      const again = async (error) => {
        if (++failed > TRIES) throw error;
        await wait(Math.min(this.pauseMs * 2 ** failed, 30 * this.pauseMs), null, { signal }).catch(() => {});
      };
      for (;;) {
        if (signal?.aborted) throw new UserError('Cancelled.');
        const buffer = Buffer.alloc(ask ? 0 : Math.min(piece, size - at));
        if (!ask) await handle.read(buffer, 0, buffer.length, at);
        const from = Date.now();
        let response;
        const stall = new AbortController();
        const timer = setTimeout(() => stall.abort(new DOMException('Too slow', 'TimeoutError')), this.pieceMs);
        try {
          response = await this.google.call(session, {
            method: 'PUT', raw: true, signal: signal ? AbortSignal.any([stall.signal, signal]) : stall.signal,
            ...(ask ? { headers: { 'Content-Range': `bytes */${size}` } } : { body: buffer, headers: { 'Content-Range': `bytes ${at}-${at + buffer.length - 1}/${size}` } }),
          });
        } catch (error) {
          if (signal?.aborted) throw new UserError('Cancelled.');
          if (!this.google.account) throw error; // signed out meanwhile
          piece = Math.max(SMALLEST_PIECE, piece / 4);
          ask = true;
          await again(new UserError('The connection to Google Drive is too slow or keeps breaking off, so the world could not be sent.', { cause: error }));
          continue;
        } finally {
          clearTimeout(timer);
        }
        if (response.ok) {
          const arrived = await response.json();
          // The state still names the last good world, so a broken one only takes up space.
          if (sha256 && arrived.sha256Checksum && arrived.sha256Checksum !== sha256) throw new UserError('The world did not arrive on Google Drive in one piece.');
          ref = arrived.headRevisionId;
          break;
        }
        if (response.status === 308) {
          const arrived = Number(/-(\d+)$/.exec(response.headers.get('range') || '')?.[1] ?? -1) + 1;
          const took = Date.now() - from;
          if (arrived > at) failed = 0;
          else if (!ask) await again(new UserError('Google Drive did not take the world. Try again in a few minutes.'));
          if (!ask && took < QUICK_MS) piece = Math.min(LARGEST_PIECE, piece * 2);
          else if (!ask && took > SLOW_MS) piece = Math.max(SMALLEST_PIECE, piece / 2);
          at = arrived;
          ask = false;
          onProgress(at, size);
          continue;
        }
        const reason = (await response.json().catch(() => ({}))).error?.errors?.[0]?.reason;
        if (reason === 'storageQuotaExceeded') throw new UserError('The Google Drive of whoever shared this server is full.');
        const error = new UserError(`Google Drive did not take the world (${reason || response.status}).`);
        if ([404, 410].includes(response.status)) { // Google forgot this upload, so it begins again
          await again(error);
          session = await this.openUpload(size);
          at = 0;
          ask = false;
        } else if (response.status >= 500 || [408, 429].includes(response.status) || /rateLimitExceeded/i.test(reason || '')) {
          ask = true;
          await again(error);
        } else throw error;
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
  const friend = cleanEmail(email);
  const message = [
    `You can now run our Minecraft server "${name}" on your own computer.`,
    `1. Install the Cubora Launcher: ${DOWNLOAD}`,
    '2. Open it and choose "Something from a friend", then "Join with Google".',
    `3. Sign in with this email address (${friend}) and choose "${name}".`,
    '4. Press Start. The world comes to your computer by itself, and goes back to all of us when you stop.',
    'You do not need the button in this email: the file only opens in the launcher.',
    `If the server is not shown there, use this code: ${code}`,
  ].join('\n');
  await google.call(`${sources.drive}/files/${file}/permissions?sendNotificationEmail=true&emailMessage=${encodeURIComponent(message)}`, {
    method: 'POST', json: { type: 'user', role: 'writer', emailAddress: friend },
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
