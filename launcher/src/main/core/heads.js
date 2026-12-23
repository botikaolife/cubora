'use strict';

/**
 * The skin of a player, for the little head on the Players page. Only Mojang is asked, and only with the
 * account's id. An offline-mode id (version 3) has no skin to look up.
 */

const sources = require('./sources');
const { request } = require('./net');

const ONLINE_ID = /^[0-9a-f]{12}4[0-9a-f]{19}$/;
const TEXTURE = /^https?:\/\/textures\.minecraft\.net\/texture\/[0-9a-f]{20,80}$/;
const MAX_BYTES = 100 * 1024;

/** The skin as a data: URL, or null when there is none. Throws when Mojang can't be asked right now. */
async function skin(uuid) {
  const id = String(uuid || '').replace(/-/g, '').toLowerCase();
  if (!ONLINE_ID.test(id)) return null;
  const profile = await request(`${sources.mojangProfile}/${id}`, { signal: AbortSignal.timeout(10_000) });
  if (profile.status === 204 || profile.status === 404) return null;
  if (!profile.ok) throw new Error(`Mojang answered ${profile.status}`);
  const textures = (await profile.json()).properties?.find((one) => one.name === 'textures')?.value;
  if (!textures) return null;
  const url = JSON.parse(Buffer.from(textures, 'base64').toString('utf8')).textures?.SKIN?.url;
  if (!TEXTURE.test(url || '')) return null;
  const image = await request(url.replace(/^http:/, 'https:'), { signal: AbortSignal.timeout(10_000) });
  if (!image.ok) throw new Error(`Mojang answered ${image.status}`);
  const bytes = Buffer.from(await image.arrayBuffer());
  if (bytes.length > MAX_BYTES || bytes.subarray(1, 4).toString('latin1') !== 'PNG') return null;
  return `data:image/png;base64,${bytes.toString('base64')}`;
}

module.exports = { skin };
