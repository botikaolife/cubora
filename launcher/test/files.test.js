'use strict';

const assert = require('node:assert/strict');
const crypto = require('node:crypto');
const fs = require('node:fs');
const http = require('node:http');
const os = require('node:os');
const path = require('node:path');
const { test } = require('node:test');
const zlib = require('node:zlib');
const backups = require('../src/main/core/backups');
const properties = require('../src/main/core/properties');
const { download } = require('../src/main/core/net');
const { findIn } = require('../src/main/core/java');
const importing = require('../src/main/core/importing');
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
  assert.deepEqual(new Store(file).data.servers, []);
  assert.ok(fs.existsSync(`${file}.broken`));
});

/** A level.dat with nothing but the version, plus a list and an array in front of it that have to be read over. */
function levelDat(version) {
  const text = (value) => Buffer.concat([Buffer.from([value.length >> 8, value.length & 255]), Buffer.from(value)]);
  const tag = (type, name, body) => Buffer.concat([Buffer.from([type]), text(name), body]);
  const end = Buffer.from([0]);
  return zlib.gzipSync(tag(10, '', Buffer.concat([
    tag(10, 'Data', Buffer.concat([
      tag(9, 'Brands', Buffer.concat([Buffer.from([8, 0, 0, 0, 1]), text('Paper')])),
      tag(12, 'Longs', Buffer.from([0, 0, 0, 1, 1, 2, 3, 4, 5, 6, 7, 8])),
      tag(10, 'Version', Buffer.concat([tag(8, 'Name', text(version)), end])),
      end,
    ])), end,
  ])));
}

test('an old server is recognised and copied, and stays as it was', async () => {
  const old = folder();
  const put = (name, body = 'x') => {
    fs.mkdirSync(path.dirname(path.join(old, name)), { recursive: true });
    fs.writeFileSync(path.join(old, name), body);
  };
  put('server.properties', 'level-name=earth\nmotd=Old one\nserver-ip=172.18.0.5\n');
  put('earth/level.dat', levelDat('1.21.4'));
  put('earth/session.lock');
  put('earth/region/r.0.0.mca', 'blocks');
  put('earth_nether/level.dat', levelDat('1.21.4'));
  put('plugins/Shop.jar');
  put('plugins/minecord.jar');
  put('plugins/Shop/config.yml');
  put('libraries/big.jar');
  put('paper-1.20.4-499.jar');
  fs.symlinkSync(old, path.join(old, 'plugins', 'loop'), 'junction');
  const found = await importing.inspect(old);
  assert.deepEqual([found.version, found.worlds.sort(), found.plugins, found.motd, found.hasCubora, found.mods], ['1.21.4', ['earth', 'earth_nether'], ['Shop'], 'Old one', false, 0]);

  const target = path.join(folder(), 'server');
  fs.mkdirSync(target);
  await importing.copy(old, target);
  assert.equal(fs.readFileSync(path.join(target, 'earth', 'region', 'r.0.0.mca'), 'utf8'), 'blocks');
  assert.ok(fs.existsSync(path.join(target, 'plugins', 'Shop', 'config.yml')));
  for (const left of ['earth/session.lock', 'libraries', 'paper-1.20.4-499.jar', 'plugins/minecord.jar', 'plugins/loop']) assert.equal(fs.existsSync(path.join(target, left)), false, left);
  assert.ok(fs.existsSync(path.join(old, 'libraries', 'big.jar')));

  assert.throws(() => importing.checkTarget(old, path.join(old, 'copy')), /outside of the old server/);
  await assert.rejects(importing.inspect(path.join(old, 'earth')), /single world/);
  await assert.rejects(importing.inspect(path.join(old, 'plugins')), /not the folder/);
});
