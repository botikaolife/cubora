'use strict';

const assert = require('node:assert/strict');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const { test } = require('node:test');
const widget = require('../src/main/core/widget');

const temporary = () => fs.mkdtempSync(path.join(os.tmpdir(), 'cubora-widget-test-'));

function server(name, state, root, players = []) {
  return {
    store: { data: { name, memoryMb: 4096 } },
    stats: async () => ({ memory: 2 * 1024 ** 3, tps: 19.8 }),
    server: { state, pid: null, players: new Map(players.map((player) => [player, { name: player }])) },
    port: () => 25570,
    bedrock: () => ({ on: false, online: false, port: 19132 }),
    file: (file) => path.join(root, file),
  };
}

const launcher = (opened, all) => ({ opened, installed: () => all });

test('the widget shows the server that is on, and nothing secret', async () => {
  const root = temporary();
  fs.writeFileSync(path.join(root, 'server.properties'), 'max-players=8\nrcon.password=secret\n');
  const off = server('Off one', 'stopped', root);
  const on = server('Friends', 'running', root, ['Anna', 'Ben']);
  const status = await widget.status(launcher(off, [off, on]));
  assert.equal(status.name, 'Friends');
  assert.deepEqual(status.players, ['Anna', 'Ben']);
  assert.equal(status.max, 8);
  assert.match(status.address, /:25570$/);
  assert.deepEqual([status.memory, status.allowed, status.tps], [2 * 1024 ** 3, 4 * 1024 ** 3, 19.8]);
  assert.deepEqual(Object.keys(status).sort(), ['address', 'allowed', 'bedrock', 'max', 'memory', 'name', 'players', 'state', 'tps']);
  Object.assign(on.store.data, { online: true, tunnel: { address: 'fun.example.net' }, bedrockTunnel: { address: 'phone.example.net' } });
  on.bedrock = () => ({ on: true, online: true, port: 19132 });
  const reachable = await widget.status(launcher(on, [on]));
  assert.deepEqual([reachable.address, reachable.bedrock], ['fun.example.net', { address: 'phone.example.net', port: 19132 }], 'the address for friends comes first');
  assert.equal((await widget.status(launcher(null, []))).name, null);
});

test('takes away a wallpaper of beta 2, and only its own folder', () => {
  const parent = temporary();
  const folder = path.join(parent, 'cubora-widget');
  fs.mkdirSync(folder);
  widget.removeWallpaper(parent);
  assert.ok(fs.existsSync(folder));
  widget.removeWallpaper(folder);
  assert.ok(!fs.existsSync(folder));
  assert.ok(fs.existsSync(parent));
});
