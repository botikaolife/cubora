'use strict';

const assert = require('node:assert/strict');
const { afterEach, test } = require('node:test');
const settings = require('../src/main/core/discord-settings');
const discord = require('../src/main/core/discord');

const GUILD = '700000000000000001';
const realFetch = global.fetch;
afterEach(() => { global.fetch = realFetch; });

/** Answers like Discord; `calls` keeps what was asked. */
function fakeDiscord(answer) {
  const calls = [];
  global.fetch = async (url, options = {}) => {
    const call = { url: String(url), method: options.method || 'GET', body: options.body && JSON.parse(options.body) };
    calls.push(call);
    const { status = 200, body } = answer(call);
    return new Response(Buffer.isBuffer(body) ? body : JSON.stringify(body ?? {}), { status });
  };
  return calls;
}

test('writes the answers of the build the way the plugin reads them', () => {
  assert.equal(settings.askSetup(GUILD), `settings discord setup ${GUILD}`);
  assert.equal(settings.askSetup(GUILD, { audience: 'friends', size: 'small', look: 'classic', names: 'new', uses: ['voice', 'tickets'] }),
    `settings discord setup ${GUILD} audience=friends;size=small;look=classic;names=new;uses=voice,tickets`);
  assert.equal(settings.askSetup(GUILD, { uses: [] }), `settings discord setup ${GUILD} uses=`);
  assert.equal(settings.build(GUILD, { look: 'dot' }, ['700000000000000002', '700000000000000003']),
    `settings discord build ${GUILD} look=dot delete=700000000000000002,700000000000000003`);
});

test('nothing else gets into the console command', () => {
  assert.throws(() => settings.askSetup('1; stop'), /Unknown Discord server/);
  assert.throws(() => settings.askSetup(GUILD, { look: 'dot delete=1' }), /Unknown answer/);
  assert.throws(() => settings.build(GUILD, { look: 'dot' }, ['1\nstop']), /Unknown Discord server or channel/);
  assert.throws(() => settings.post(GUILD, 'secrets', GUILD), /Unknown message/);
});

test('reads the plan, and a refusal as an answer', () => {
  assert.deepEqual(settings.parseSetup('Cubora discord setup: {"id":"1"}'), { id: '1' });
  assert.ok(settings.isSetup('Cubora discord failed: no'));
  assert.ok(!settings.isSetup('Steve joined the game'));
});

test('the bot switches its missing intents on by itself', async () => {
  const calls = fakeDiscord(({ method, body }) => ({ body: { id: '9', name: 'x', bot: { username: 'Cubora' }, flags: method === 'PATCH' ? body.flags : 1 << 13 } }));
  assert.deepEqual((await discord.check('a.b.c')).missing, []);
  assert.deepEqual(calls[1].body, { flags: (1 << 13) | (1 << 15) | (1 << 19) });
});

test('names the intents when Discord does not allow that', async () => {
  fakeDiscord(({ method }) => (method === 'PATCH' ? { status: 400, body: { message: 'no' } } : { body: { id: '9', name: 'x', flags: 0 } }));
  assert.deepEqual((await discord.check('a.b.c')).missing, ['Server Members Intent', 'Message Content Intent']);
});

test('writes as the bot, and never pings everyone', async () => {
  const calls = fakeDiscord(() => ({ body: {} }));
  await discord.write('a.b.c', GUILD, ' Hi @everyone ');
  assert.deepEqual(calls[0].body, { content: 'Hi @everyone', allowed_mentions: { parse: ['users', 'roles'] } });
  await assert.rejects(discord.write('a.b.c', GUILD, '  '), /Write something/);
  await assert.rejects(discord.write('a.b.c', GUILD, 'x'.repeat(2001)), /2000/);
});

test('shows the pictures the bot has, also moving ones', async () => {
  const calls = fakeDiscord(({ url }) => (url.includes('cdn.') ? { body: Buffer.from('GIF89a..') } : { body: { id: GUILD, username: 'Cubora', avatar: 'a_12', banner: null } }));
  const now = await discord.profile('a.b.c');
  assert.equal(now.name, 'Cubora');
  assert.match(now.avatar, /^data:image\/gif;base64,/);
  assert.equal(now.banner, null);
  assert.match(calls[1].url, /\/avatars\/700000000000000001\/a_12\.gif/);
});

test('only something that can be a token is taken from the clipboard', () => {
  const token = `${'M'.repeat(24)}.Gabcde.${'x'.repeat(38)}`;
  assert.equal(discord.pastedToken(` ${token}\n`), token);
  assert.equal(discord.pastedToken('my password'), null);
});
