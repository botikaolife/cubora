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
  assert.throws(() => bedrock.parsePasted('hello'), /no token/);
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
