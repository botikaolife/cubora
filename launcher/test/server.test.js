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
  if (line === 'password code Alma') say('Cubora login code for Alma: AB23CD');
  if (line === 'password code Korte') say('Cubora login failed: That is not a Minecraft name.');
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

const temporary = () => fs.mkdtempSync(path.join(os.tmpdir(), 'cubora-'));
const launcherIn = (dataDir) => new Launcher({ dataDir, version: '1.0.0', bundledPlugin: 'none', protect: (x) => x, reveal: (x) => x });
const PAPER = { version: '1.21.11', build: 1 };

test('nothing is installed without the EULA, and names can not carry commands', async () => {
  const dataDir = temporary();
  const launcher = launcherIn(dataDir);
  await assert.rejects(launcher.install({ root: path.join(dataDir, 'x'), eula: false }), /EULA/);
  assert.equal(fs.existsSync(path.join(dataDir, 'x')), false);
  assert.equal(launcher.store.data.servers.length, 0);
  const server = launcher.adopt(launcher.store.add({ installed: true, root: dataDir, paper: PAPER }));
  assert.throws(() => server.player('op', 'Alma\nstop'), /not a Minecraft name/);
  assert.throws(() => server.player('constructor', 'Alma'), /Unknown action/);
});

test('what waits for the next start already shows on the player lists', () => {
  const launcher = launcherIn(temporary());
  const server = launcher.adopt(launcher.store.add({ installed: true, root: temporary(), paper: PAPER }));
  server.player('allow', 'Alma');
  server.player('allow', 'Korte');
  server.player('op', 'Alma');
  server.player('disallow', 'korte');
  const people = server.people();
  assert.deepEqual([people.whitelist, people.operators, people.everyone], [['Alma'], ['Alma'], ['Alma']]);
});

test('a launcher from before several servers keeps its one server and opens it', () => {
  const dataDir = temporary();
  const root = temporary();
  fs.writeFileSync(path.join(dataDir, 'launcher.json'), JSON.stringify({ root, installed: true, paper: PAPER, memoryMb: 2048, token: 'safe:x', bot: { id: '1', name: 'Bot' } }));
  const launcher = launcherIn(dataDir);
  const state = launcher.snapshot();
  assert.deepEqual([state.servers.length, state.root, state.memoryMb, state.bot.name], [1, root, 2048, 'Bot']);
  assert.equal(state.open, state.servers[0].id);
  launcher.current.store.set({ memoryMb: 3072 });
  assert.equal(launcherIn(dataDir).snapshot().memoryMb, 3072, 'and is saved in the new form');
});

test('with several servers one is chosen, and each keeps its own things', () => {
  const dataDir = temporary();
  const launcher = launcherIn(dataDir);
  const [a, b] = ['A', 'B'].map((name) => launcher.adopt(launcher.store.add({ name, installed: true, root: temporary(), paper: PAPER })));
  assert.equal(launcherIn(dataDir).snapshot().open, null);
  assert.throws(() => launcher.current, /Open a server/);
  launcher.open(a.id);
  launcher.current.player('op', 'Alma');
  launcher.open(b.id);
  assert.deepEqual(launcher.snapshot().operators, []);
  b.server.state = 'running';
  assert.equal(launcher.portUser(25565, a), 'B');
  assert.throws(() => launcher.forget(b.id), /Stop the server/);
  b.server.state = 'stopped';
  launcher.forget(b.id);
  assert.deepEqual([launcher.snapshot().open, launcherIn(dataDir).snapshot().servers.map((one) => one.name)], [null, ['A']]);
  assert.ok(fs.existsSync(b.store.data.root), 'its folder stays');
});

test('the setup becomes work for the first start, from plain vanilla', () => {
  const launcher = launcherIn(temporary());
  const server = launcher.adopt(launcher.store.add({}));
  const options = { root: temporary(), version: '1.21.11', name: 'My §aserver', maxPlayers: 5, difficulty: 'easy', whitelist: true, memoryMb: 2048, eula: true };
  const plan = server.plan({ ...options, owner: 'Alma', features: ['shop', 'nonsense'], games: true, worlds: [{ kind: 'skyblock' }, { kind: 'survival', name: 'Survival' }] });
  assert.deepEqual(Object.keys(plan.pendingSettings), ['economy.enabled', 'shop.enabled', 'arenas.enabled', 'groups.owner']);
  assert.deepEqual(plan.pendingWorlds.map((one) => one.id), ['skyblock', 'survival_2']);
  assert.equal(plan.settings.motd, 'My server');
  assert.deepEqual(server.plan({ ...options, worlds: [{ kind: 'lifesteal' }, { kind: 'hardcore' }] }).pendingWorlds.map((one) => one.id), ['lifesteal', 'hardcore']);
  assert.throws(() => server.plan({ ...options, worlds: [{ kind: 'x' }] }), /Unknown kind/);
});

test('every server gets a folder of its own', () => {
  const launcher = launcherIn(temporary());
  assert.equal(path.basename(launcher.suggestRoot('Árvíz: ../tükör')), 'Arviz tukor');
  assert.equal(path.basename(launcher.suggestRoot('CON')), 'CON server');
  assert.equal(path.basename(launcher.suggestRoot('🙂')), 'server');
});

test('password login waits for the first start, and a code is asked for and kept out of the console', async () => {
  const launcher = launcherIn(temporary());
  const root = temporary();
  const server = launcher.adopt(launcher.store.add({ installed: true, root, paper: PAPER }));
  fs.mkdirSync(path.join(root, 'server'), { recursive: true });
  assert.equal(server.snapshot().settings['online-mode'], 'true');
  server.saveSettings({ 'online-mode': false });
  assert.match(fs.readFileSync(path.join(root, 'server', 'server.properties'), 'utf8'), /^online-mode=false$/m);
  await server.setPasswordLogin(true);
  assert.deepEqual(server.snapshot().waitingSettings, { 'login.enabled': 'on' });
  server.store.set({ features: [{ id: 'homes', status: 'on', settings: [] }] });
  await assert.rejects(server.setPasswordLogin(true), /too old/);
  await assert.rejects(server.passwordCode('Alma'), /Start the server first/);
  server.server = await started();
  await assert.rejects(server.passwordCode('Alma\nstop'), /not a Minecraft name/);
  assert.equal(await server.passwordCode('Alma'), 'AB23CD');
  assert.ok(!server.server.lines.some((line) => line.includes('AB23CD')));
  await assert.rejects(server.passwordCode('Korte'), /not a Minecraft name/);
  await server.server.stop();
});
