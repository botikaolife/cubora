'use strict';

const assert = require('node:assert/strict');
const { spawn } = require('node:child_process');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const { test } = require('node:test');
const leftover = require('../src/main/core/leftover');
const remove = require('../src/main/core/remove');
const { Launcher } = require('../src/main/core/launcher');

const temporary = () => fs.realpathSync(fs.mkdtempSync(path.join(os.tmpdir(), 'cubora-')));
const launcherIn = (dataDir = temporary()) => new Launcher({ dataDir, version: '1.0.0', bundledPlugin: 'none', protect: (x) => x, reveal: (x) => x });

/** A server as the launcher sets it up: server/ and backups/ in the folder of the user. */
function serverIn(launcher, name = 'A', root = path.join(temporary(), name)) {
  fs.mkdirSync(path.join(root, 'server', 'world'), { recursive: true });
  fs.mkdirSync(path.join(root, 'backups'), { recursive: true });
  fs.writeFileSync(path.join(root, 'server', 'server.properties'), 'max-players=5\n');
  fs.writeFileSync(path.join(root, 'server', 'world', 'level.dat'), Buffer.alloc(5000));
  fs.writeFileSync(path.join(root, 'backups', 'one.zip'), Buffer.alloc(3000));
  return launcher.adopt(launcher.store.add({ name, installed: true, root, paper: { version: '1.21.11', build: 1, jar: 'paper.jar' } }));
}
const root = (server) => server.store.data.root;
const whole = (server) => fs.existsSync(path.join(root(server), 'server', 'world', 'level.dat')) && fs.existsSync(path.join(root(server), 'backups', 'one.zip'));

test('deletes this server and nothing next to it', async () => {
  const dataDir = temporary();
  const launcher = launcherIn(dataDir);
  const parent = temporary();
  const [a, b] = ['A', 'B'].map((name) => serverIn(launcher, name, path.join(parent, name)));
  fs.writeFileSync(path.join(root(a), 'my notes.txt'), 'keep');
  const { bytes, root: shown } = await launcher.sizeOnDisk(a.id);
  assert.deepEqual([bytes, shown], [5000 + 3000 + 14, root(a)]);
  await launcher.deleteServer(a.id, 'delete');
  assert.deepEqual(fs.readdirSync(root(a)), ['my notes.txt']);
  assert.ok(whole(b));
  assert.deepEqual(launcherIn(dataDir).snapshot().servers.map((one) => one.name), ['B']);
  await launcher.deleteServer(b.id, ' Delete ');
  assert.deepEqual(fs.readdirSync(parent), ['A'], 'an empty folder goes too');
  assert.deepEqual(launcher.snapshot().removed, []);
});

test('nothing is deleted without the word, while it is on, or while friends share it', async () => {
  const launcher = launcherIn();
  const a = serverIn(launcher);
  await assert.rejects(launcher.deleteServer(a.id, 'yes'), /Type delete/);
  await assert.rejects(launcher.deleteServer(a.id), /Type delete/);
  await assert.rejects(launcher.deleteServer('../..', 'delete'), /Unknown server/);
  for (const state of ['starting', 'running', 'stopping']) {
    a.server.state = state;
    await assert.rejects(launcher.deleteServer(a.id, 'delete'), /Stop the server/);
  }
  a.server.state = 'stopped';
  a.busy = 'backup';
  await assert.rejects(launcher.deleteServer(a.id, 'delete'), /Stop the server/);
  a.busy = null;
  a.store.set({ shared: { place: { kind: 'folder', folder: temporary() } } });
  await assert.rejects(launcher.deleteServer(a.id, 'delete'), /Stop sharing/);
  assert.ok(whole(a));
});

test('refuses main folders, links and folders that hold something else', async () => {
  const launcher = launcherIn();
  const refused = async (server, why) => {
    await assert.rejects(launcher.deleteServer(server.id, 'delete'), why);
    await assert.rejects(launcher.sizeOnDisk(server.id), why);
    assert.equal(launcher.installed().includes(server), true, 'it stays in the list');
  };
  const parts = (folder, keep = [], home = os.homedir()) => remove.parts({ root: folder }, keep, home);
  assert.throws(() => parts(path.parse(os.tmpdir()).root), /main folder/);
  assert.throws(() => parts(os.homedir()), /main folder/);
  assert.throws(() => parts(path.dirname(os.homedir())), /main folder/);
  assert.throws(() => parts('server'), /not known/);
  assert.throws(() => parts(null), /not known/);
  assert.deepEqual(parts(path.join(temporary(), 'gone')), []);

  const a = serverIn(launcher);
  // Another server inside this one's folder, also one that is off the list.
  const inner = serverIn(launcher, 'Inner', path.join(root(a), 'server', 'inner'));
  await refused(a, /Something else/);
  launcher.forget(inner.id);
  await refused(a, /Something else/);
  assert.ok(whole(a) && whole(inner));

  // The folder it was once copied from, and the launcher's own.
  const c = serverIn(launcher, 'C');
  c.store.set({ from: path.join(root(c), 'server', 'world') });
  await refused(c, /Something else/);
  assert.throws(() => remove.parts({ root: root(c) }, [path.join(root(c), 'server')], os.homedir()), /Something else/);

  // Looks like a server's folder, but is not.
  const e = serverIn(launcher, 'E');
  fs.rmSync(path.join(root(e), 'server', 'server.properties'));
  await refused(e, /no server in this folder/);

  const target = serverIn(launcher, 'Target');
  const f = serverIn(launcher, 'F');
  fs.rmSync(path.join(root(f), 'server'), { recursive: true });
  fs.symlinkSync(path.join(root(target), 'server'), path.join(root(f), 'server'), 'junction');
  await refused(f, /link/);
  assert.ok(whole(target));
});

test('links inside a server are removed, not followed', async () => {
  const launcher = launcherIn();
  const a = serverIn(launcher);
  const outside = temporary();
  fs.writeFileSync(path.join(outside, 'precious.txt'), 'x');
  fs.symlinkSync(outside, path.join(root(a), 'server', 'plugins'), 'junction');
  await launcher.deleteServer(a.id, 'delete');
  assert.ok(!fs.existsSync(root(a)));
  assert.ok(fs.existsSync(path.join(outside, 'precious.txt')));
});

test('off the list and back again, with everything the launcher knew', () => {
  const dataDir = temporary();
  const launcher = launcherIn(dataDir);
  const a = serverIn(launcher);
  a.store.set({ memoryMb: 3072, token: 'safe:x' });
  launcher.open(a.id);
  launcher.forget(a.id);
  assert.ok(whole(a));
  const later = launcherIn(dataDir);
  assert.deepEqual([later.snapshot().servers, later.snapshot().removed.map((one) => [one.name, one.there])], [[], [['A', true]]]);
  later.bringBack(a.id);
  later.open(a.id);
  assert.deepEqual([later.snapshot().id, later.snapshot().memoryMb, later.snapshot().removed], [a.id, 3072, []]);
  later.forget(a.id);
  fs.rmSync(root(a), { recursive: true });
  assert.throws(() => later.bringBack(a.id), /not there any more/);
  later.dropRemoved(a.id);
  assert.deepEqual(launcherIn(dataDir).snapshot().removed, []);
});

test('ends a program that outlived its launcher, but no other process', { skip: process.platform === 'win32' }, async () => {
  const folder = temporary();
  const child = spawn(process.execPath, ['-e', 'setInterval(() => {}, 1000)']);
  const gone = new Promise((resolve) => { child.once('exit', resolve); });
  leftover.remember(folder, child.pid, '/elsewhere/cloudflared');
  assert.equal(await leftover.end(folder), false, 'the number belongs to another program by now');
  leftover.remember(folder, child.pid, fs.realpathSync(process.execPath));
  assert.equal(await leftover.end(folder), true);
  await gone;
  assert.equal(await leftover.end(folder), false);
});
