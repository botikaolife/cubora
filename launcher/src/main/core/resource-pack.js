'use strict';

/**
 * A resource pack is not sent by the server: each player's game downloads it from a web address. The launcher fetches
 * it once, to check it and to tell Minecraft its checksum.
 */

const crypto = require('node:crypto');
const fs = require('node:fs');
const path = require('node:path');
const { UserError, request } = require('./net');
const { withZip } = require('./zip');

const MAX = 250 * 1024 * 1024; // what Minecraft accepts

/** An https address, with the usual share links turned into ones that give the file itself. */
function address(text) {
  let url;
  try {
    url = new URL(String(text).trim());
  } catch {
    throw new UserError('That is not a web address.');
  }
  if (url.protocol !== 'https:') throw new UserError('The address has to start with https://.');
  if (/(^|\.)dropbox\.com$/.test(url.hostname)) url.searchParams.set('dl', '1');
  return url.href;
}

/** Downloads the pack to check it. Resolves with its SHA-1, which players' games compare. */
async function check(url, folder, { signal, onProgress = () => {} } = {}) {
  await fs.promises.mkdir(folder, { recursive: true });
  const file = path.join(folder, `pack-${crypto.randomBytes(4).toString('hex')}.zip`);
  const stop = AbortSignal.any([AbortSignal.timeout(10 * 60_000), ...(signal ? [signal] : [])]);
  let out;
  try {
    const response = await request(url, { signal: stop });
    if (!response.ok) throw new UserError(`The address answered with an error (${response.status}).`);
    const total = Number(response.headers.get('content-length')) || 0;
    const hash = crypto.createHash('sha1');
    let done = 0;
    out = await fs.promises.open(file, 'w');
    for await (const chunk of response.body) {
      done += chunk.length;
      if (done > MAX) throw new UserError('Minecraft does not take packs over 250 MB.');
      hash.update(chunk);
      await out.writeFile(chunk);
      onProgress(done, total);
    }
    await out.close();
    out = null;
    let pack = false;
    try {
      pack = withZip(file, (_, entries) => entries.has('pack.mcmeta'));
    } catch { /* not a zip at all */ }
    if (!pack) {
      throw new UserError('This address does not give a resource pack. It has to be the direct download link of a zip with pack.mcmeta at its top, not a web page about it.');
    }
    return hash.digest('hex');
  } catch (error) {
    if (signal?.aborted) throw new UserError('Cancelled.');
    if (error instanceof UserError) throw error;
    throw new UserError('The pack could not be downloaded. Check the address and your internet connection.', { cause: error });
  } finally {
    if (out) await out.close().catch(() => {});
    await fs.promises.rm(file, { force: true }).catch(() => {});
  }
}

module.exports = { address, check };
