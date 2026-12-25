'use strict';

const assert = require('node:assert/strict');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const zlib = require('node:zlib');
const { test } = require('node:test');
const plugins = require('../src/main/core/plugins');
const resourcePack = require('../src/main/core/resource-pack');
const { processor, TPS } = require('../src/main/core/stats');
const { Launcher } = require('../src/main/core/launcher');

const temporary = () => fs.mkdtempSync(path.join(os.tmpdir(), 'cubora-'));

/** A small zip with the given files, as a jar is one. */
function zip(file, entries) {
  const locals = [];
  const directory = [];
  let at = 0;
  for (const [name, text] of Object.entries(entries)) {
    const data = zlib.deflateRawSync(Buffer.from(text));
    const local = Buffer.alloc(30);
    local.writeUInt32LE(0x04034b50, 0);
    local.writeUInt16LE(8, 8);
    local.writeUInt32LE(data.length, 18);
    local.writeUInt16LE(name.length, 26);
    const central = Buffer.alloc(46);
    central.writeUInt32LE(0x02014b50, 0);
    central.writeUInt16LE(8, 10);
    central.writeUInt32LE(data.length, 20);
    central.writeUInt16LE(name.length, 28);
    central.writeUInt32LE(at, 42);
    locals.push(local, Buffer.from(name), data);
    directory.push(central, Buffer.from(name));
    at += 30 + name.length + data.length;
  }
  const end = Buffer.alloc(22);
  end.writeUInt32LE(0x06054b50, 0);
  end.writeUInt32LE(Buffer.concat(directory).length, 12);
  end.writeUInt32LE(at, 16);
  fs.writeFileSync(file, Buffer.concat([...locals, ...directory, end]));
  return file;
}

const jar = (folder, file, yml) => zip(path.join(folder, file), { 'plugin.yml': yml });

test('plugins are added, replaced, switched off and removed, but never Cubora', async () => {
  const from = temporary();
  const folder = temporary();
  const minecraft = '1.21.1';
  const chat = jar(from, 'chat-1.jar', "name: Chat\nversion: '1.0'\napi-version: '1.20'\ndepend: [Vault]\n");
  await plugins.add(folder, chat, { minecraft, running: false });
  let [one] = plugins.list(folder, minecraft);
  assert.deepEqual([one.name, one.version, one.on], ['Chat', '1.0', true]);
  assert.match(one.problems.join(), /Needs Vault/);

  const newer = jar(from, 'chat-2.jar', 'name: Chat\nversion: 2.0\napi-version: 26.1\n');
  await assert.rejects(plugins.add(folder, newer, { minecraft, running: true }), /Stop the server/);
  assert.match((await plugins.add(folder, newer, { minecraft, running: false })).warning, /26.1 or newer/);
  assert.deepEqual(plugins.list(folder, minecraft).map((plugin) => plugin.file), ['chat-2.jar']);

  await plugins.setOn(folder, minecraft, 'chat-2.jar', false);
  [one] = plugins.list(folder, minecraft);
  assert.deepEqual([one.file, one.on], ['chat-2.jar.off', false]);
  await plugins.setOn(folder, minecraft, 'chat-2.jar.off', true);

  jar(folder, 'cubora.jar', 'name: Cubora\nversion: 1\n');
  await assert.rejects(plugins.remove(folder, minecraft, 'cubora.jar'), /can not be changed/);
  await assert.rejects(plugins.remove(folder, minecraft, '../chat-2.jar'), /Unknown plugin/);
  await plugins.remove(folder, minecraft, 'chat-2.jar');
  assert.deepEqual(plugins.list(folder, minecraft).map((plugin) => plugin.name), ['Cubora']);
});

test('a mod or a broken file is not taken for a plugin', async () => {
  const from = temporary();
  const options = { minecraft: '1.21.1', running: false };
  await assert.rejects(plugins.add(temporary(), zip(path.join(from, 'mod.jar'), { 'fabric.mod.json': '{}' }), options), /is a mod/);
  fs.writeFileSync(path.join(from, 'broken.jar'), 'not a zip');
  await assert.rejects(plugins.add(temporary(), path.join(from, 'broken.jar'), options), /damaged/);
  assert.deepEqual(plugins.describe('name: A\ndepend:\n  - B\n  - "C"\n').depend, ['B', 'C']);
});

test('a resource pack address has to be https, and Dropbox links give the file', () => {
  assert.throws(() => resourcePack.address('http://example.com/a.zip'), /https/);
  assert.throws(() => resourcePack.address('nonsense'), /web address/);
  assert.equal(resourcePack.address('https://www.dropbox.com/s/x/a.zip?dl=0'), 'https://www.dropbox.com/s/x/a.zip?dl=1');
});

test('tick speed and processor share are read', () => {
  assert.equal(TPS.exec('TPS from last 1m, 5m, 15m: *20.0, 19.5, 20.0')[1], '20.0');
  assert.equal(processor({ at: 0, seconds: 1 }, { at: 10_000, seconds: 11 }, 4), 25);
});

test('settings Minecraft has not written yet show their usual value', () => {
  const launcher = new Launcher({ dataDir: temporary(), version: '1.0.0', bundledPlugin: 'none', protect: (x) => x, reveal: (x) => x });
  const root = temporary();
  const server = launcher.adopt(launcher.store.add({ installed: true, root, paper: { version: '26.3', build: 1 } }));
  fs.mkdirSync(path.join(root, 'server'));
  const { settings, autoUpdate } = server.snapshot();
  assert.deepEqual([settings.hardcore, settings['spawn-protection'], 'pvp' in settings, autoUpdate], ['false', '16', false, false]);
  server.saveSettings({ hardcore: 'true', autoUpdate: true });
  assert.deepEqual([server.snapshot().settings.hardcore, server.snapshot().autoUpdate], ['true', true]);
});

test('every theme has its file, and the launcher remembers the chosen one', () => {
  const { THEMES } = require('../src/main/core/themes');
  const renderer = path.join(__dirname, '..', 'src', 'renderer');
  const page = fs.readFileSync(path.join(renderer, 'index.html'), 'utf8');
  for (const { id } of THEMES.slice(1)) {
    assert.ok(page.includes(`themes/${id}.css`), id);
    assert.ok(fs.readFileSync(path.join(renderer, 'themes', `${id}.css`), 'utf8').includes(`data-theme="${id}"`), id);
  }
  const dataDir = fs.mkdtempSync(path.join(os.tmpdir(), 'cubora-prefs-'));
  const launcher = new Launcher({ dataDir, version: '1.0.0' });
  assert.deepEqual(launcher.preferences(), { theme: 'dark', language: null, tray: false, liveKey: '' });
  assert.throws(() => launcher.setPreferences({ theme: '../x' }), /Unknown theme/);
  launcher.setPreferences({ theme: 'black' });
  assert.deepEqual(new Launcher({ dataDir, version: '1.0.0' }).preferences(), { theme: 'black', language: null, tray: false, liveKey: '' });
});

test('the suggested memory grows with the players', () => {
  const { recommended } = require('../src/main/core/memory-table');
  assert.deepEqual([1, 10, 11, 20, 21].map(recommended), [2048, 2048, 3072, 3072, 4096]);
});

test('a game rule is only offered where Minecraft has it', () => {
  const world = require('../src/main/core/world');
  const ids = (version) => world.rulesFor(version).map(([id]) => id);
  assert.ok(!ids('1.20.1').includes('pvp'));
  assert.ok(ids('1.21.11').includes('pvp') && ids('26.3').includes('pvp'));
  assert.equal(world.ruleName(world.RULES.fallDamage, '1.20.1'), 'fallDamage');
  assert.equal(world.ruleName(world.RULES.fallDamage, '26.3'), 'fall_damage');
});

test('a taken port names the server that has it and offers one that nobody uses', async () => {
  const dataDir = fs.mkdtempSync(path.join(os.tmpdir(), 'cubora-ports-'));
  const launcher = new Launcher({ dataDir, version: '1.0.0' });
  const add = (name, state) => {
    const server = launcher.adopt(launcher.store.add({ name, installed: true, root: path.join(dataDir, name) }));
    server.port = () => 45565;
    server.server.state = state;
    return server;
  };
  const first = add('First', 'running');
  launcher.opened = add('Second', 'stopped');
  const clash = await launcher.portClash();
  assert.deepEqual([clash.port, clash.other, clash.id], [45565, 'First', first.id]);
  assert.notEqual(clash.free, 45565);
  first.server.state = 'stopped';
  assert.equal(await launcher.portClash(), null);
});
