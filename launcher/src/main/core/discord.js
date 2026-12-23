'use strict';

const sources = require('./sources');
const { UserError, request } = require('./net');

// Application flags: the full and the "limited" (under 100 servers) form of each intent.
const SERVER_MEMBERS = (1 << 14) | (1 << 15);
const MESSAGE_CONTENT = (1 << 18) | (1 << 19);

// What MineCord's Discord features use. Never Administrator.
const PERMISSIONS = [
  1, 2, 4, 5, 6, 7, 10, 11, 13, 14, 15, 16, 18, 20, 22, 23, 24, 27, 28, 30, 33, 34, 35, 36, 38, 40,
].reduce((sum, bit) => sum | (1n << BigInt(bit)), 0n);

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

module.exports = { PERMISSIONS, check, inviteUrl };
