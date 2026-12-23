'use strict';

const assert = require('node:assert/strict');
const crypto = require('node:crypto');
const fs = require('node:fs');
const http = require('node:http');
const os = require('node:os');
const path = require('node:path');
const { test } = require('node:test');
const backups = require('../src/main/core/backups');
const properties = require('../src/main/core/properties');
const { download } = require('../src/main/core/net');
const { findIn } = require('../src/main/core/java');
const { Store } = require('../src/main/core/store');

const folder = () => fs.mkdtempSync(path.join(os.tmpdir(), 'minecord launcher '));

test('server.properties keeps comments and unknown keys, and survives special characters', () => {
  const before = '#Minecraft server properties\nmotd=Old\nlevel-seed=\nunknown.key=a\\:b\n';
  const after = properties.change(before, { motd: 'Árvíz \\ é', 'max-players': 5 });
  assert.match(after, /^#Minecraft server properties\nmotd=/);
  assert.match(after, /unknown\.key=a\\:b/);
  assert.deepEqual(properties.parse(after), { motd: 'Árvíz \\ é', 'level-seed': '', 'unknown.key': 'a:b', 'max-players': '5' });
  assert.equal(properties.parse(properties.change('', { motd: 'a\nenable-rcon=true' }))['enable-rcon'], undefined);
});

test('a download is only kept when its checksum fits', async (t) => {
  const body = crypto.randomBytes(200_000);
  const sha256 = crypto.createHash('sha256').update(body).digest('hex');
  let requests = 0;
  const server = http.createServer((_, response) => { requests++; response.end(body); });
  await new Promise((resolve) => server.listen(0, '127.0.0.1', resolve));
  t.after(() => server.close());
  const url = `http://127.0.0.1:${server.address().port}/file`;
  const file = path.join(folder(), 'sub', 'file.jar');

  await assert.rejects(download(url, file, { sha256: 'a'.repeat(64) }), /did not arrive intact/);
  assert.equal(fs.existsSync(file) || fs.existsSync(`${file}.part`), false);
  await assert.rejects(download(url, file, {}), /No checksum/);
  await download(url, file, { sha256 });
  assert.deepEqual(fs.readFileSync(file), body);
  const before = requests;
  await download(url, file, { sha256 });
  assert.equal(requests, before, 'a correct file is not downloaded again');
});

test('a backup brings back what was there and keeps what it replaces', async () => {
  const root = folder();
  const server = path.join(root, 'server');
  const store = path.join(root, 'backups');
  fs.mkdirSync(path.join(server, 'world'), { recursive: true });
  fs.mkdirSync(path.join(server, 'libraries'));
  fs.writeFileSync(path.join(server, 'world', 'level.dat'), 'old');
  fs.writeFileSync(path.join(server, 'libraries', 'big.jar'), 'library');
  fs.writeFileSync(path.join(server, 'paper-1.21.11-1.jar'), 'paper');
  const id = await backups.create(server, store, { kind: 'manual', paper: '1.21.11', plugin: null });
  assert.equal(backups.list(store)[0].id, id);

  fs.writeFileSync(path.join(server, 'world', 'level.dat'), 'new');
  const aside = await backups.restore(server, store, id);
  assert.equal(fs.readFileSync(path.join(server, 'world', 'level.dat'), 'utf8'), 'old');
  assert.equal(fs.readFileSync(path.join(aside, 'world', 'level.dat'), 'utf8'), 'new');
  assert.ok(fs.existsSync(path.join(server, 'libraries', 'big.jar')) && fs.existsSync(path.join(server, 'paper-1.21.11-1.jar')));
  await assert.rejects(async () => backups.restore(server, store, '../server'), /Unknown backup/);
});

test('a damaged backup leaves the server alone', async () => {
  const root = folder();
  const server = path.join(root, 'server');
  fs.mkdirSync(server);
  fs.writeFileSync(path.join(server, 'keep.txt'), 'x');
  fs.writeFileSync(path.join(root, '2026-01-01_00-00-00.tar.gz'), 'not an archive');
  await assert.rejects(backups.restore(server, root, '2026-01-01_00-00-00'), /could not be put back/);
  assert.ok(fs.existsSync(path.join(server, 'keep.txt')));
});

test('Java is found in both kinds of archive', () => {
  const exe = process.platform === 'win32' ? 'java.exe' : 'java';
  for (const inner of [['bin'], ['Contents', 'Home', 'bin']]) {
    const root = folder();
    const bin = path.join(root, 'jdk-25+36-jre', ...inner);
    fs.mkdirSync(bin, { recursive: true });
    fs.writeFileSync(path.join(bin, exe), '');
    assert.equal(findIn(root), path.join(bin, exe));
  }
  assert.equal(findIn('/does/not/exist'), null);
});

test('an unreadable settings file is set aside', () => {
  const file = path.join(folder(), 'launcher.json');
  fs.writeFileSync(file, '{broken');
  assert.equal(new Store(file).data.installed, false);
  assert.ok(fs.existsSync(`${file}.broken`));
});
