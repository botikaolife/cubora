'use strict';

const assert = require('node:assert/strict');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const { test } = require('node:test');
const bedrock = require('../src/main/core/bedrock');

const serverDir = () => fs.mkdtempSync(path.join(os.tmpdir(), 'cubora-'));
const read = (dir) => fs.readFileSync(path.join(dir, bedrock.CONFIG), 'utf8');
const PASTED = `bedrock:
  port: 19132
  webrtc-port: 41234
  transport: nethernet
  signaling:
    mode: nxs
    nxs:
      endpoint: https://nethernet.playit.gg
      token: "secret-token_123"
java:
  auth-type: floodgate
`;

test('changes one line of YAML and keeps the rest', () => {
  const text = '# Geyser\nbedrock:\n  # the port\n  port: 19132\n  signaling:\n    mode: builtin\njava:\n  auth-type: online\n';
  const changed = bedrock.set(bedrock.set(text, ['bedrock', 'signaling', 'mode'], 'nxs'), ['java', 'auth-type'], 'floodgate');
  assert.equal(changed, text.replace('builtin', 'nxs').replace('online', 'floodgate'));
  const added = bedrock.set(changed, ['bedrock', 'signaling', 'nxs', 'token'], "'x'");
  assert.equal(bedrock.get(added, ['bedrock', 'signaling', 'nxs', 'token']), 'x');
  assert.equal(bedrock.get(added, ['bedrock', 'port']), '19132');
  assert.equal(bedrock.get(added, ['java', 'auth-type']), 'floodgate');
});

test('takes the token from what playit.gg offers to copy, and only from playit.gg', () => {
  assert.deepEqual(bedrock.parsePasted(PASTED), { token: 'secret-token_123', endpoint: 'https://nethernet.playit.gg', mediaPort: 41234 });
  assert.throws(() => bedrock.parsePasted('hello'), /not the text from playit/);
  assert.throws(() => bedrock.parsePasted(PASTED.replace('nethernet.playit.gg', 'evil.example')), /playit/);
});

test('writes the settings for the same Wi-Fi, then for playit, and keeps the token out of a copy', () => {
  const dir = serverDir();
  bedrock.configure(dir);
  assert.equal(bedrock.get(read(dir), ['bedrock', 'signaling', 'mode']), 'builtin');
  assert.equal(bedrock.state(dir, '26.3').online, false);
  bedrock.configure(dir, bedrock.parsePasted(PASTED));
  assert.deepEqual(bedrock.state(dir, '26.3'), { on: false, online: true, port: 19132, mediaPort: 41234 });
  const copy = bedrock.withoutToken(read(dir));
  assert.ok(!copy.includes('secret-token'));
  assert.equal(bedrock.get(copy, ['bedrock', 'signaling', 'mode']), 'builtin');
  assert.equal(bedrock.withoutToken(copy), null);
});

/** A plugin file as far as the launcher looks: a zip with a plugin.yml. */
function jar(file, name) {
  const zip = new (require('yazl').ZipFile)();
  zip.addBuffer(Buffer.from(`name: ${name}\nversion: '1'\nmain: a.B\n`), 'plugin.yml');
  zip.end();
  fs.mkdirSync(path.dirname(file), { recursive: true });
  return new Promise((resolve) => { zip.outputStream.pipe(fs.createWriteStream(file)).on('close', () => resolve(file)); });
}

test('switched while the server is on: seen at once, done at the next start, and one copied text does for all servers', async (t) => {
  const { Launcher } = require('../src/main/core/launcher');
  const temporary = () => fs.mkdtempSync(path.join(os.tmpdir(), 'cubora-'));
  const launcher = new Launcher({ dataDir: temporary(), version: '1.0.0', bundledPlugin: 'none', protect: (x) => x, reveal: (x) => x });
  const [a, b] = ['A', 'B'].map((name) => launcher.adopt(launcher.store.add({ name, installed: true, root: temporary(), paper: { version: '26.3', build: 1 } })));
  const seen = [];
  t.mock.method(bedrock, 'fetchAll', async (_, folder, { onProgress }) => {
    onProgress(1, 2);
    seen.push(a.snapshot().bedrock.coming, a.busy);
    return [await jar(path.join(folder, 'Geyser-Spigot.jar'), 'Geyser-Spigot'), await jar(path.join(folder, 'floodgate-spigot.jar'), 'floodgate')];
  });
  a.server.state = 'running';
  await a.setBedrock(true);
  assert.deepEqual(seen, [true, 'bedrock'], 'the switch can show that it is coming');
  const now = () => { const { on, waiting, coming } = a.snapshot().bedrock; return [on, waiting, coming]; };
  assert.deepEqual(now(), [false, true, false]);
  await a.setBedrock(false);
  assert.deepEqual(now(), [false, null, false], 'taken back');
  await a.setBedrock(true);
  a.server.state = 'stopped';
  await a.applyBedrock();
  assert.deepEqual(now(), [true, null, false]);
  a.server.state = 'running';
  await a.setBedrock(false);
  assert.deepEqual(now(), [true, false, false], 'its files are in use until it stops');
  await a.setBedrock(true);
  assert.deepEqual(now(), [true, null, false]);

  await b.setBedrock(true);
  assert.equal(b.snapshot().bedrock.online, false);
  a.store.set({ bedrockTunnel: { id: 't', address: 'a-b.tun.ply.gg' } });
  a.connectBedrock(PASTED);
  assert.equal(a.snapshot().bedrock.restart, true);
  assert.equal(b.snapshot().bedrock.online, true, 'the other one got the same settings');
  assert.equal(b.store.data.bedrockTunnel.id, 't');
  launcher.friends.forgetTunnel('t');
  assert.deepEqual([a, b].map((one) => one.snapshot().bedrock.online), [false, false], 'they are worth nothing for the next address');
});
