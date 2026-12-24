'use strict';

const assert = require('node:assert/strict');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const test = require('node:test');
const archive = require('../src/main/core/archive');
const backups = require('../src/main/core/backups');
const importing = require('../src/main/core/importing');
const oldName = require('../src/main/core/old-name');
const { run, TAR } = require('../src/main/core/run');

const temporary = () => fs.mkdtempSync(path.join(os.tmpdir(), 'cubora old '));
const put = (folder, name, body = 'x') => {
  fs.mkdirSync(path.dirname(path.join(folder, name)), { recursive: true });
  fs.writeFileSync(path.join(folder, name), body);
};
const read = (folder, name) => fs.readFileSync(path.join(folder, name), 'utf8');

test('the settings folder of the launcher moves once, and never over newer settings', () => {
  const appData = temporary();
  const now = path.join(appData, 'Cubora Launcher');
  assert.equal(oldName.settingsFolder(appData, now), now, 'a new user');
  put(appData, 'MineCord Launcher/launcher.json', 'old');
  put(appData, 'MineCord Launcher/java/21/bin', 'java');
  put(appData, 'Cubora Launcher/Cache/x');

  fs.symlinkSync('pc-1', path.join(appData, 'MineCord Launcher', 'SingletonLock'));
  assert.equal(oldName.settingsFolder(appData, now), path.join(appData, 'MineCord Launcher'), 'still open');
  fs.unlinkSync(path.join(appData, 'MineCord Launcher', 'SingletonLock'));

  assert.equal(oldName.settingsFolder(appData, now), now);
  assert.deepEqual([read(now, 'launcher.json'), read(now, 'java/21/bin')], ['old', 'java']);
  assert.equal(fs.existsSync(path.join(appData, 'MineCord Launcher')), false);

  put(appData, 'MineCord Launcher/launcher.json', 'older');
  assert.equal(oldName.settingsFolder(appData, now), now);
  assert.equal(read(now, 'launcher.json'), 'old');
});

test('a server from before is found, brought in without its old plugin file, and shared without its token', async () => {
  const old = temporary();
  put(old, 'server.properties', 'level-name=world\n');
  put(old, 'plugins/minecord.jar');
  put(old, 'plugins/Minecord/minecord.db');
  put(old, 'plugins/Minecord/config.yml', 'token: "abc.def"\n');
  put(old, 'plugins/Minecord/backups/one.zip');
  assert.equal(oldName.dataFolder(old), path.join(old, 'plugins', 'Minecord'));
  const found = await importing.inspect(old);
  assert.deepEqual([found.hasCubora, found.plugins], [true, []]);
  assert.equal(archive.configToken(old), 'abc.def');

  const copy = temporary();
  await importing.copy(old, copy);
  assert.equal(fs.existsSync(path.join(copy, 'plugins', 'minecord.jar')), false);
  assert.ok(fs.existsSync(path.join(copy, 'plugins', 'Minecord', 'minecord.db')));

  const zip = path.join(temporary(), 'server.zip');
  await archive.pack(old, zip);
  const out = temporary();
  await archive.unpack(zip, out);
  assert.equal(read(out, 'plugins/Minecord/config.yml'), 'token: "YOUR_BOT_TOKEN_HERE"\n');
  assert.equal(fs.existsSync(path.join(out, 'plugins', 'Minecord', 'backups')), false);
});

test('a backup made before the new name can be put back', async () => {
  const root = temporary();
  const server = path.join(root, 'server');
  put(server, 'plugins/Cubora/cubora.db', 'new');
  put(server, 'plugins/Cubora/backups/one.zip', 'kept');
  const backupDir = path.join(root, 'backups');
  const made = temporary();
  put(made, 'server/plugins/Minecord/config.yml', 'a: 1\n');
  put(made, 'server/plugins/minecord.jar');
  put(made, 'minecord-live-copy.db', 'old');
  fs.mkdirSync(backupDir);
  await run(TAR, ['-czf', path.join(backupDir, '2026-12-24_10-00-00.tar.gz'), '-C', made, 'minecord-live-copy.db', '-C', path.join(made, 'server'), './plugins']);
  await backups.restore(server, backupDir, '2026-12-24_10-00-00');
  assert.equal(oldName.dataFolder(server), path.join(server, 'plugins', 'Minecord'));
  assert.deepEqual([read(server, 'plugins/Minecord/minecord.db'), read(server, 'plugins/Minecord/backups/one.zip')], ['old', 'kept']);
});
