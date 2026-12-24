'use strict';

/**
 * A shared server on Google Drive. It is always the same three files, because a friend's launcher can only reach the
 * files that friend picked once: the state, and two for the world, written in turns so that the last good one stays.
 */

const fs = require('node:fs');
const sources = require('./sources');
const { UserError, download } = require('./net');

const CHUNK = 16 * 1024 * 1024; // Google wants multiples of 256 KB
const TRIES = 5;
const EMAIL = /^[^\s@,;<>"]+@[^\s@,;<>"]+\.[^\s@,;<>"]+$/;

class Drive {
  /** @param files the ids of [state, world, world] */
  constructor(files, google) {
    if (!Array.isArray(files) || files.length !== 3 || !files.every((id) => /^[\w-]+$/.test(id))) throw new UserError('Unknown shared place.');
    Object.assign(this, { files, google, settleMs: 4000 });
  }

  async read() {
    const response = await this.google.call(`${sources.drive}/files/${this.files[0]}?alt=media`);
    const text = await response.text();
    try {
      const state = JSON.parse(text);
      return state.format ? state : null; // {} is what createPlace put there
    } catch (error) {
      throw new UserError('What is in the shared place is damaged.', { cause: error });
    }
  }

  async write(state) {
    await this.google.call(`${sources.driveUpload}/files/${this.files[0]}?uploadType=media`, { method: 'PATCH', json: state });
  }

  async put(file, turn, { onProgress = () => {}, signal } = {}) {
    const id = this.files[1 + (turn % 2)];
    const { size } = await fs.promises.stat(file);
    const start = await this.google.call(`${sources.driveUpload}/files/${id}?uploadType=resumable`, {
      method: 'PATCH', json: {}, headers: { 'X-Upload-Content-Type': 'application/zip', 'X-Upload-Content-Length': String(size) },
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
        if (response.ok) break;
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
    await this.dropOld(id);
    return id;
  }

  /** Google keeps old versions of a file for a month, and they fill the Drive. */
  async dropOld(id) {
    try {
      const { revisions } = await (await this.google.call(`${sources.drive}/files/${id}/revisions?fields=revisions(id)&pageSize=200`)).json();
      for (const old of revisions.slice(0, -1)) await this.google.call(`${sources.drive}/files/${id}/revisions/${old.id}`, { method: 'DELETE' });
    } catch { /* only costs space */ }
  }

  async get(world, file, options) {
    if (!this.files.slice(1).includes(world.ref)) throw new UserError('What is in the shared place is damaged.');
    return download(`${sources.drive}/files/${world.ref}?alt=media`, file, { sha256: world.sha256, size: world.size, headers: await this.google.header(), ...options });
  }
}

/** Makes the three files in a new folder of the signed in user. */
async function createPlace(google, name) {
  const make = async (values) => (await (await google.call(`${sources.drive}/files?fields=id`, { method: 'POST', json: values })).json()).id;
  const folder = await make({ name: `Cubora: ${name}`, mimeType: 'application/vnd.google-apps.folder' });
  const files = [];
  for (const file of ['1 state.json', '2 world.zip', '3 world.zip']) {
    files.push(await make({ name: file, parents: [folder], mimeType: file.endsWith('json') ? 'application/json' : 'application/zip' }));
  }
  await google.call(`${sources.driveUpload}/files/${files[0]}?uploadType=media`, { method: 'PATCH', json: {} });
  return { kind: 'google', files, driveFolder: folder };
}

/** Lets chosen people read and change the files. Google writes them an email with the code. */
async function invite(google, folder, email, code) {
  const emailAddress = String(email).trim();
  if (!EMAIL.test(emailAddress)) throw new UserError('Enter the email address of your friend’s Google account.');
  const message = `Come and run our Minecraft server in turns. In the Cubora Launcher choose Add a server, Something from a friend, and enter this code: ${code}`;
  await google.call(`${sources.drive}/files/${folder}/permissions?sendNotificationEmail=true&emailMessage=${encodeURIComponent(message)}`, {
    method: 'POST', json: { type: 'user', role: 'writer', emailAddress },
  });
}

async function people(google, folder) {
  const { permissions } = await (await google.call(`${sources.drive}/files/${folder}/permissions?fields=permissions(id,emailAddress,role)`)).json();
  return permissions.map(({ id, emailAddress, role }) => ({ id, email: emailAddress, owner: role === 'owner' }));
}

async function uninvite(google, folder, id) {
  if (!/^\w+$/.test(id)) throw new UserError('Unknown person.');
  await google.call(`${sources.drive}/files/${folder}/permissions/${id}`, { method: 'DELETE' });
}

module.exports = { Drive, createPlace, invite, people, uninvite };
