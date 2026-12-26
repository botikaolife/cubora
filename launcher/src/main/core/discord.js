'use strict';

const sources = require('./sources');
const { UserError, request } = require('./net');

// Application flags: the full and the "limited" (under 100 servers) form of each intent.
const SERVER_MEMBERS = (1 << 14) | (1 << 15);
const MESSAGE_CONTENT = (1 << 18) | (1 << 19);

// The limited forms are the only flags Discord lets an application change itself.
const WANTED = (1 << 15) | (1 << 19);
const PRESENCE = 1 << 13;

function missingIntents(flags) {
  const missing = [];
  if (!(flags & SERVER_MEMBERS)) missing.push('Server Members Intent');
  if (!(flags & MESSAGE_CONTENT)) missing.push('Message Content Intent');
  return missing;
}

// Administrator: the bot can build and change the Discord server without a list of separate rights.
// The other side of it: whoever gets the token can do anything on that Discord server.
const PERMISSIONS = 8n;

/**
 * Without Administrator: every right Cubora's own features ask for, one bit each (discord.com/developers, Permissions).
 * The Administrator role for operators can't be given this way.
 */
const SMALLER = [0, 1, 2, 4, 5, 6, 7, 10, 11, 13, 14, 15, 16, 17, 18, 20, 21, 22, 23, 24, 27, 28, 29, 30, 33, 34, 35, 38, 40]
  .reduce((sum, bit) => sum | (1n << BigInt(bit)), 0n);

/** Asks Discord whose token this is. The token goes to Discord only. */
async function check(raw) {
  const token = String(raw || '').trim().replace(/^Bot /i, '').replace(/^["']|["']$/g, '');
  if (!/^[\w-]+\.[\w-]+\.[\w-]+$/.test(token)) {
    throw new UserError('That does not look like a bot token. A token has three parts with dots between them. It is not the application ID, public key or client secret.');
  }
  const response = await request(`${sources.discord}/applications/@me`, {
    headers: { Authorization: `Bot ${token}` }, signal: AbortSignal.timeout(20_000),
  });
  if (response.status === 401) throw new UserError('Discord does not accept this token. Press "Reset Token" on the Bot page and copy the new one.');
  if (!response.ok) throw new UserError(`Discord answered with an error (${response.status}). Try again in a few minutes.`);
  const app = await response.json();
  let missing = missingIntents(app.flags);
  if (missing.length) {
    // The bot may switch them on for itself while it is in fewer than 100 servers.
    try {
      missing = missingIntents((await api(token, '/applications/@me', { method: 'PATCH', body: { flags: (app.flags & PRESENCE) | WANTED } })).flags);
    } catch {
      // The page then says which ones to switch on by hand.
    }
  }
  return { token, bot: { id: String(app.id), name: String(app.bot?.username || app.name) }, missing };
}

/** `integration_type=0` is Guild Install: added to a server. A User Install can't take the scope "bot". */
function inviteUrl(id, smaller = false) {
  if (!/^\d{15,22}$/.test(id)) throw new UserError('Connect the bot first.');
  return `https://discord.com/oauth2/authorize?client_id=${id}&scope=bot+applications.commands&permissions=${smaller ? SMALLER : PERMISSIONS}&integration_type=0`;
}

// ---- after the bot is connected: where it is, a test message, its name and pictures ---------------

const PICTURE_LIMIT = 8 * 1024 * 1024;
const PICTURE_TYPES = [['png', '89504e47'], ['jpeg', 'ffd8ff'], ['gif', '47494638']];
const TEST_MESSAGE = 'Test from the Cubora launcher. If you can read this, go back to the launcher and press "Yes, it arrived".';

/** One call as the bot. A refusal becomes a sentence the user can act on. */
async function api(token, path, { method = 'GET', body } = {}, tries = 0) {
  const response = await request(`${sources.discord}${path}`, {
    method,
    headers: { Authorization: `Bot ${token}`, ...(body && { 'Content-Type': 'application/json' }) },
    body: body && JSON.stringify(body),
    signal: AbortSignal.timeout(30_000),
  });
  if (response.ok) return response.json();
  const answer = await response.json().catch(() => ({}));
  if (response.status === 401) throw new UserError('Discord does not accept the saved token any more. Disconnect the bot and connect it with a new token.');
  if (response.status === 403 || response.status === 404) throw new UserError('The bot is not allowed to do this there. Invite it again, or give its role Administrator.');
  if (response.status === 429) {
    const seconds = Math.max(0, Number(answer.retry_after ?? 60) || 0);
    // A short wait is not worth a word. A long one goes to the page, which counts down and tries again.
    if (seconds <= 5 && tries < 3) {
      await new Promise((resolve) => setTimeout(resolve, seconds * 1000 + 250));
      return api(token, path, { method, body }, tries + 1);
    }
    throw new UserError(`Discord is busy. Wait ${Math.ceil(seconds)} s.`);
  }
  // Discord explains a refused name or picture somewhere inside "errors".
  const reason = /"message":"([^"]+)"/.exec(JSON.stringify(answer.errors || {}))?.[1] || answer.message;
  throw new UserError(reason ? `Discord did not accept this: ${reason}` : `Discord answered with an error (${response.status}). Try again in a few minutes.`);
}

const snowflake = (id) => {
  if (!/^\d{15,22}$/.test(id)) throw new UserError('Unknown Discord server or channel.');
  return id;
};

/** The Discord servers the bot was invited to. */
async function servers(token) {
  const list = await api(token, '/users/@me/guilds');
  return list.map((one) => ({ id: String(one.id), name: String(one.name), admin: (BigInt(one.permissions || 0) & PERMISSIONS) !== 0n }));
}

/** The text channels of one of them, the likeliest chat first. */
async function channels(token, server) {
  const list = await api(token, `/guilds/${snowflake(server)}/channels`);
  const likely = (name) => (/minecraft/i.test(name) ? 0 : /general|chat/i.test(name) ? 1 : 2);
  return list.filter((one) => one.type === 0)
    .sort((a, b) => likely(a.name) - likely(b.name) || a.position - b.position)
    .map((one) => ({ id: String(one.id), name: String(one.name) }));
}

async function sendTest(token, channel) {
  await api(token, `/channels/${snowflake(channel)}/messages`, { method: 'POST', body: { content: TEST_MESSAGE, allowed_mentions: { parse: [] } } });
}

/** Writes as the bot. Only people and roles named in the text are pinged, never everyone. */
async function write(token, channel, text) {
  const content = String(text || '').trim();
  if (!content) throw new UserError('Write something first.');
  if (content.length > 2000) throw new UserError('A message on Discord has at most 2000 characters.');
  await api(token, `/channels/${snowflake(channel)}/messages`, { method: 'POST', body: { content, allowed_mentions: { parse: ['users', 'roles'] } } });
}

/** The name and pictures the bot has on Discord now. A picture that can't be fetched is left out. */
async function profile(token) {
  const user = await api(token, '/users/@me');
  const fetched = async (kind, hash, size) => {
    if (!/^\w+$/.test(hash || '')) return null;
    try {
      const response = await request(`${sources.discordPictures}/${kind}/${snowflake(String(user.id))}/${hash}.${hash.startsWith('a_') ? 'gif' : 'png'}?size=${size}`, { signal: AbortSignal.timeout(20_000) });
      return response.ok ? picture(Buffer.from(await response.arrayBuffer())) : null;
    } catch {
      return null;
    }
  };
  const [avatar, banner] = await Promise.all([fetched('avatars', user.avatar, 128), fetched('banners', user.banner, 480)]);
  return { name: String(user.username), avatar, banner };
}

const LOOKS_LIKE_TOKEN = /^[\w-]{20,}\.[\w-]{5,}\.[\w-]{20,}$/;
/** What was copied, if it can be a token; anything else stays where it is. */
const pastedToken = (text) => (LOOKS_LIKE_TOKEN.test(String(text).trim()) ? String(text).trim() : null);

/** A chosen picture file as the data address Discord takes. */
function picture(bytes) {
  const start = bytes.subarray(0, 4).toString('hex');
  const type = PICTURE_TYPES.find(([, magic]) => start.startsWith(magic))?.[0];
  if (!type) throw new UserError('Choose a PNG, JPG or GIF picture.');
  if (bytes.length > PICTURE_LIMIT) throw new UserError('This picture is larger than 8 MB. Choose a smaller one.');
  return `data:image/${type};base64,${bytes.toString('base64')}`;
}

/** Changes what is given and leaves the rest: the bot's name, profile picture and banner. */
async function saveProfile(token, { name, avatar, banner } = {}) {
  const body = {};
  if (name !== undefined) {
    body.username = String(name).trim();
    if (body.username.length < 2 || body.username.length > 32) throw new UserError('A name has 2 to 32 characters.');
  }
  for (const [key, value] of Object.entries({ avatar, banner })) {
    if (value === undefined) continue;
    if (!/^data:image\/(png|jpeg|gif);base64,[A-Za-z0-9+/=]+$/.test(value)) throw new UserError('Choose a PNG, JPG or GIF picture.');
    body[key] = value;
  }
  if (!Object.keys(body).length) throw new UserError('Change the name or choose a picture first.');
  const user = await api(token, '/users/@me', { method: 'PATCH', body });
  return { name: String(user.username) };
}

module.exports = { PERMISSIONS, SMALLER, check, inviteUrl, servers, channels, sendTest, write, profile, pastedToken, picture, saveProfile };
