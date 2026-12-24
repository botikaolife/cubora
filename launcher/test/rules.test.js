'use strict';

const assert = require('node:assert/strict');
const { test } = require('node:test');
const features = require('../src/main/core/features');
const paper = require('../src/main/core/paper');
const releases = require('../src/main/core/releases');
const { majorVersion } = require('../src/main/core/java');
const { inviteUrl } = require('../src/main/core/discord');
const heads = require('../src/main/core/heads');
const net = require('../src/main/core/net');
const world = require('../src/main/core/world');
const worlds = require('../src/main/core/worlds');

const LIST = [
  'Cubora settings',
  'Jobs (jobs): on [set in-game] - Earn money: /jobs.',
  '  Needs: Economy (economy).',
  '  Commands: /jobs.',
  '  jobs.max-jobs = 2 [default; default 2; 1 to 20] - Jobs one player may have at once.',
  '  jobs.ignore-placed = on [default; default on; on or off] - Placed blocks pay nothing.',
  'Chat format (chat): off [default] - Chat format with ranks.',
  '  chat.format = [x] {name} [y] [set in-game; default &7{name}; up to 200 characters] - Chat line: {name}; & colours.',
  '  chat.suffix = (empty) [default; default (empty); up to 20 characters] - Text after it.',
];

test('the answer to /settings list becomes modules and settings', () => {
  assert.ok(LIST.every(features.isListLine));
  assert.ok(!features.isListLine('Alma joined the game'));
  const modules = features.parse(LIST);
  assert.deepEqual(modules.map((one) => [one.id, one.status, one.settings.length]), [['jobs', 'on', 2], ['chat', 'off', 2]]);
  assert.equal(modules[1].settings[0].value, '[x] {name} [y]');
  assert.equal(modules[1].settings[1].value, '');
  assert.deepEqual(modules[0].notes[0], { label: 'Needs', text: 'Economy (economy).' });
});

test('values are checked before Cubora gets them', () => {
  const modules = features.parse(LIST);
  const check = (key, value) => features.check(features.find(modules, key), value);
  assert.equal(check('jobs.enabled', false).value, 'off');
  assert.equal(check('jobs.max-jobs', '20').value, '20');
  assert.ok(check('jobs.max-jobs', '21').error);
  assert.ok(check('jobs.max-jobs', '1.5').error);
  assert.equal(check('chat.format', 'a\nstop').value, 'a stop');
  assert.equal(features.find(modules, 'nothing.here'), null);
});

test('only finished Minecraft versions from 1.20.1 on are offered, newest first', () => {
  const project = { versions: { 26.4: ['26.4.1', '26.4-rc-1'], 1.21: ['1.21.11', '1.21.9', '1.21.11-pre3', '1.21'], '1.20': ['1.20.1', '1.20'], 1.19: ['1.19.4'] } };
  assert.deepEqual(paper.usable(project), ['26.4.1', '1.21.11', '1.21.9', '1.21', '1.20.1']);
});

test('only tuning options are taken from the Paper list', () => {
  assert.deepEqual(paper.safeFlags(['-XX:+UseG1GC', '-XX:+AlwaysPreTouch', '-XX:MaxGCPauseMillis=200', '-javaagent:x.jar', '-XX:OnError=rm -rf']), ['-XX:+UseG1GC', '-XX:MaxGCPauseMillis=200']);
  assert.deepEqual(paper.safeFlags(undefined), []);
});

test('versions compare the way people expect', () => {
  assert.equal(releases.compare('1.10.0', '1.9.9'), 1);
  assert.equal(releases.compare('v1.0.0', '1.0.0'), 0);
  assert.equal(releases.compare('1.0.0-SNAPSHOT', '1.0.0'), -1);
  assert.equal(releases.compare('1.0.0-rc.10', '1.0.0-rc.9'), 1);
  assert.equal(majorVersion('openjdk version "21.0.3" 2024-04-16'), 21);
  assert.equal(majorVersion('java version "1.8.0_392"'), 8);
  assert.equal(majorVersion('nothing'), 0);
});

test('the invitation asks for Administrator and only takes a real id', () => {
  const permissions = BigInt(new URL(inviteUrl('123456789012345678')).searchParams.get('permissions'));
  assert.equal(permissions, 8n);
  assert.throws(() => inviteUrl('1&permissions=8'));
});

test('game rules are read and named for every Minecraft version', () => {
  assert.deepEqual(world.ANSWER.exec('Gamerule keepInventory is currently set to: false').slice(1), ['keepInventory', 'false']);
  assert.deepEqual(world.ANSWER.exec('Game rule keep_inventory is now set to true').slice(1), ['keep_inventory', 'true']);
  assert.ok(!world.ANSWER.test('<Alma> Gamerule keepInventory is currently set to: true'));
  assert.equal(world.ruleName(world.RULES.alwaysDay, '1.21.10'), 'doDaylightCycle');
  assert.equal(world.ruleName(world.RULES.alwaysDay, '1.21.11'), 'advance_time');
  assert.equal(world.ruleName(world.RULES.alwaysDay, '26.3'), 'advance_time');
});

test('a head is only looked up at Mojang, for a real account', async () => {
  const asked = [];
  const skinUrl = `http://textures.minecraft.net/texture/${'a'.repeat(60)}`;
  const textures = (url) => Buffer.from(JSON.stringify({ textures: { SKIN: { url } } })).toString('base64');
  let address = skinUrl;
  net.useFetch(async (url) => {
    asked.push(new URL(url).host);
    return url.includes('/profile/')
      ? new Response(JSON.stringify({ properties: [{ name: 'textures', value: textures(address) }] }))
      : new Response(Buffer.from('\x89PNG-and-so-on', 'latin1'));
  });
  assert.equal(await heads.skin('b50ad385-829d-3141-a216-7e7d7539ba7f'), null); // offline mode
  assert.equal(asked.length, 0);
  assert.match(await heads.skin('069a79f4-44e9-4726-a5be-fca90e38aaf5'), /^data:image\/png;base64,/);
  assert.deepEqual(asked, ['sessionserver.mojang.com', 'textures.minecraft.net']);
  address = 'https://example.com/texture/1';
  assert.equal(await heads.skin('069a79f4-44e9-4726-a5be-fca90e38aaf5'), null);
  assert.equal(asked.length, 3);
});

test('the list of worlds is only taken when it is whole, and only listed things can be changed', () => {
  const one = (id, main) => `Cubora world: ${JSON.stringify({ id, name: id, kind: id, main, key: `minecraft:${main ? 'overworld' : `cubora_${id}`}`, worlds: [id],
    features: [{ id: 'homes', name: 'Homes', about: '', on: true, server: true }, { id: 'shop', name: 'Shop', about: '', on: false, server: true, locked: true }],
    rules: [{ id: 'difficulty', name: 'Difficulty', type: 'choice', options: ['easy', 'hard'], value: 'easy' }] })}`;
  const lines = ['Cubora worlds: {"version":1,"lobby":"ready","count":2,"kinds":[]}', one('survival', true), one('skyblock', false)];
  assert.ok(lines.every(worlds.isListLine) && !lines.some(worlds.isAnswer));
  assert.equal(worlds.parse(lines.slice(0, 2)), null);
  assert.equal(worlds.parse([]), null);
  const known = worlds.parse(lines);
  assert.equal(worlds.change(known, 'skyblock', 'homes', false).command, 'worlds set skyblock homes off');
  assert.equal(worlds.change(known, 'skyblock', 'difficulty', 'hard').command, 'worlds set skyblock difficulty hard');
  assert.throws(() => worlds.change(known, 'skyblock', 'difficulty', 'hard\nstop'), /Choose one of/);
  assert.throws(() => worlds.change(known, 'skyblock', 'shop', true), /does not fit/);
  assert.throws(() => worlds.change(known, 'skyblock', 'x', true), /Unknown setting/);
  assert.equal(worlds.inside(worlds.find(known, 'skyblock'), 'time set day'), 'execute in minecraft:cubora_skyblock run time set day');
  assert.deepEqual(worlds.answer('Cubora worlds failed: No.'), { ok: false, text: 'No.' });
});
