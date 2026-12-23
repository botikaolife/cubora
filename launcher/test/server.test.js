'use strict';

const assert = require('node:assert/strict');
const os = require('node:os');
const path = require('node:path');
const fs = require('node:fs');
const { once } = require('node:events');
const { test } = require('node:test');
const { Server } = require('../src/main/core/server');
const { Launcher } = require('../src/main/core/launcher');

// Stands in for Paper: starts, lets a player in, answers one question and stops when told.
const FAKE = `
const say = (text) => console.log('[12:00:00 INFO]: ' + text);
say('Done (1.234s)! For help, type "help"');
say('Alma[/127.0.0.1:5000] logged in with entity id 1 at (0, 0, 0)');
say('<Alma> Korte[/127.0.0.1:1] logged in with entity id 2');
require('readline').createInterface({ input: process.stdin }).on('line', (line) => {
  if (line === 'ask') { say('answer 1'); say('something else'); say('System chat: answer 2'); }
  if (line === 'leave') say('Alma lost connection: Disconnected');
  if (line === 'crash') process.exit(3);
  if (line === 'stop') { say('Stopping the server'); process.exit(0); }
});`;

async function started() {
  const server = new Server();
  server.start({ java: process.execPath, args: ['-e', FAKE], cwd: os.tmpdir(), env: process.env });
  while (server.state !== 'running' || !server.players.size) await once(server, 'players');
  return server;
}

test('the console tells who is on, and chat can not pretend', async () => {
  const server = await started();
  await new Promise((resolve) => setTimeout(resolve, 100));
  assert.deepEqual([...server.players.keys()], ['Alma']);
  server.command('leave');
  await once(server, 'players');
  assert.equal(server.players.size, 0);
  await server.stop();
});

test('answers are collected and kept out of the console', async () => {
  const server = await started();
  assert.deepEqual(await server.ask(['ask'], (text) => text.startsWith('answer'), { idleMs: 100 }), ['answer 1', 'answer 2']);
  assert.ok(server.lines.some((line) => line.includes('something else')));
  assert.ok(!server.lines.some((line) => line.includes('answer')));
  await server.stop();
});

test('a stop is expected, a crash is not', async () => {
  let server = await started();
  let exit = once(server, 'exit');
  await server.stop();
  assert.equal((await exit)[0].expected, true);
  server = await started();
  exit = once(server, 'exit');
  server.command('crash');
  const [result] = await exit;
  assert.deepEqual([result.expected, result.code, result.ready], [false, 3, true]);
  assert.throws(() => server.command('list'), /Start the server first/);
});

test('nothing is installed without the EULA, and names can not carry commands', async () => {
  const dataDir = fs.mkdtempSync(path.join(os.tmpdir(), 'minecord-'));
  const launcher = new Launcher({ dataDir, version: '1.0.0', bundledPlugin: 'none', protect: (x) => x, reveal: (x) => x });
  await assert.rejects(launcher.install({ root: path.join(dataDir, 'x'), eula: false }), /EULA/);
  assert.equal(fs.existsSync(path.join(dataDir, 'x')), false);
  launcher.store.set({ installed: true, root: dataDir });
  assert.throws(() => launcher.player('op', 'Alma\nstop'), /not a Minecraft name/);
  assert.throws(() => launcher.player('constructor', 'Alma'), /Unknown action/);
});

test('what waits for the next start already shows on the player lists', () => {
  const dataDir = fs.mkdtempSync(path.join(os.tmpdir(), 'minecord-'));
  const launcher = new Launcher({ dataDir, version: '1.0.0', bundledPlugin: 'none', protect: (x) => x, reveal: (x) => x });
  launcher.store.set({ installed: true, root: dataDir, paper: { version: '1.21.11', build: 1 } });
  launcher.player('allow', 'Alma');
  launcher.player('allow', 'Korte');
  launcher.player('op', 'Alma');
  launcher.player('disallow', 'korte');
  const people = launcher.people();
  assert.deepEqual([people.whitelist, people.operators, people.everyone], [['Alma'], ['Alma'], ['Alma']]);
});
