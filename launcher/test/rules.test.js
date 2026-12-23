'use strict';

const assert = require('node:assert/strict');
const { test } = require('node:test');
const features = require('../src/main/core/features');
const paper = require('../src/main/core/paper');
const releases = require('../src/main/core/releases');
const { majorVersion } = require('../src/main/core/java');
const { inviteUrl } = require('../src/main/core/discord');

const LIST = [
  'Minecord settings',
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

test('values are checked before MineCord gets them', () => {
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

test('the invitation never asks for Administrator', () => {
  const permissions = BigInt(new URL(inviteUrl('123456789012345678')).searchParams.get('permissions'));
  assert.equal(permissions & 8n, 0n);
  assert.throws(() => inviteUrl('1&permissions=8'));
});
