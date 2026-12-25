'use strict';

const assert = require('node:assert/strict');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const { test } = require('node:test');
const { Launcher } = require('../src/main/core/launcher');

const temporary = () => fs.mkdtempSync(path.join(os.tmpdir(), 'cubora-'));
const wait = (ms) => new Promise((resolve) => { setTimeout(resolve, ms); });
const LINE = '[12:00:00 INFO]: [Cubora] Cubora is ready: players can join.';

/** A server whose process is only pretended. */
function pretend(values = {}) {
  const launcher = new Launcher({ dataDir: temporary(), version: '1.0.0', bundledPlugin: 'none', protect: (x) => x, reveal: (x) => x });
  const one = launcher.adopt(launcher.store.add({ name: 'A', installed: true, root: temporary(), paper: { version: '1.21.11', build: 1 }, plugin: { version: '1.0.0', sha256: 'x' }, features: [], ...values }));
  let done;
  one.afterStart = () => new Promise((resolve) => { done = resolve; });
  const told = [];
  launcher.on('ready', (what) => told.push(what));
  one.server.startedAt = Date.now() - 5000;
  one.server.setState('starting');
  return { launcher, one, told, finish: async () => { done(); await wait(5); }, ready: () => one.snapshot().server.ready };
}

test('ready means that Cubora said so and the launcher has done its part', async () => {
  const { one, told, finish, ready } = pretend();
  assert.equal(one.snapshot().server.expectedMs, 60_000);
  one.server.setState('running');
  one.server.handle('[12:00:00 INFO]: <Alma> Cubora is ready: players can join.');
  await finish();
  assert.equal(ready(), false, 'a player can not say it');
  one.server.handle(LINE);
  await wait(5);
  assert.equal(ready(), true);
  assert.equal(told.length, 1);
  assert.ok(one.store.data.startMs >= 5000, 'remembered for the next time');
  one.server.setState('stopping');
  assert.equal(ready(), false);
  one.server.setState('stopped');
  one.server.setState('starting');
  assert.equal(one.snapshot().server.expectedMs, one.store.data.startMs);
});

test('the line may come first; worlds that are still being made count too', async () => {
  const { one, finish, ready } = pretend({ features: null, pendingWorlds: [{ id: 'a' }, { id: 'b' }] });
  assert.equal(one.snapshot().server.expectedMs, 3 * 60_000 + 2 * 45_000);
  one.server.setState('running');
  one.server.handle(LINE);
  await wait(5);
  assert.equal(ready(), false);
  await finish();
  assert.equal(ready(), true);
  assert.equal(one.store.data.startMs, null, 'the first start says nothing about the next');
});

test('an older Cubora says nothing, and a server that stopped is never ready', async () => {
  const old = pretend({ plugin: { version: '0.9.0', sha256: 'x' } });
  old.one.readyWait = 30;
  old.one.server.setState('running');
  await old.finish();
  assert.equal(old.ready(), false);
  await wait(60);
  assert.equal(old.ready(), true);

  const off = pretend();
  off.one.server.setState('running');
  await off.finish();
  off.one.server.setState('stopped');
  off.one.server.emit('exit', { expected: true });
  await wait(5);
  assert.deepEqual([off.ready(), off.told], [false, []]);
});
