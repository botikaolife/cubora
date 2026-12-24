'use strict';

const sources = require('./sources');
const { UserError, request } = require('./net');

// Application flags: the full and the "limited" (under 100 servers) form of each intent.
const SERVER_MEMBERS = (1 << 14) | (1 << 15);
const MESSAGE_CONTENT = (1 << 18) | (1 << 19);

// Administrator: the bot can build and change the Discord server without a list of separate rights.
// The other side of it: whoever gets the token can do anything on that Discord server.
const PERMISSIONS = 8n;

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
  const missing = [];
  if (!(app.flags & SERVER_MEMBERS)) missing.push('Server Members Intent');
  if (!(app.flags & MESSAGE_CONTENT)) missing.push('Message Content Intent');
  return { token, bot: { id: String(app.id), name: String(app.bot?.username || app.name) }, missing };
}

function inviteUrl(id) {
  if (!/^\d{15,22}$/.test(id)) throw new UserError('Connect the bot first.');
  return `https://discord.com/oauth2/authorize?client_id=${id}&scope=bot+applications.commands&permissions=${PERMISSIONS}`;
}

// ---- after the bot is connected: where it is, a test message, its name and pictures ---------------

const PICTURE_LIMIT = 8 * 1024 * 1024;
const PICTURE_TYPES = [['png', '89504e47'], ['jpeg', 'ffd8ff'], ['gif', '47494638']];
const TEST_MESSAGE = 'Test from the Cubora launcher. If you can read this, go back to the launcher and press "Yes, it arrived".';

/** One call as the bot. A refusal becomes a sentence the user can act on. */
async function api(token, path, { method = 'GET', body } = {}) {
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
    const minutes = Math.max(1, Math.ceil((Number(answer.retry_after) || 60) / 60));
    throw new UserError(`Discord says this was done too often. Try again in ${minutes} min.`);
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

module.exports = { PERMISSIONS, check, inviteUrl, servers, channels, sendTest, picture, saveProfile };
