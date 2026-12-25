'use strict';

/**
 * The skin of a player, for the little head on the Players page. Only Mojang is asked, with the account's id, or with
 * the player's name when the server knows no real account id: an offline-mode id (version 3) has no skin of its own.
 */

const sources = require('./sources');
const { request } = require('./net');

const ONLINE_ID = /^[0-9a-f]{12}4[0-9a-f]{19}$/;
const TEXTURE = /^https?:\/\/textures\.minecraft\.net\/texture\/[0-9a-f]{20,80}$/;
const MAX_BYTES = 100 * 1024;
const NAME = /^\w{3,16}$/; // Bedrock names start with a dot and are not Mojang's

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

/** The skin that goes with a player: by their real id, or else by their name. Null when there is none. */
async function find(name, uuid) {
  if (ONLINE_ID.test(String(uuid || '').replace(/-/g, '').toLowerCase())) return skin(uuid);
  if (!NAME.test(name)) return null;
  const account = await request(`${sources.mojangName}/${name}`, { signal: AbortSignal.timeout(10_000) });
  if (account.status === 204 || account.status === 404) return null; // nobody has this name
  if (!account.ok) throw new Error(`Mojang answered ${account.status}`);
  return skin((await account.json()).id);
}

module.exports = { find, skin };
