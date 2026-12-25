'use strict';

const assert = require('node:assert/strict');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const { test } = require('node:test');
const report = require('../src/main/core/report');

test('a problem report has no addresses, keys, passwords or chat in it', () => {
  const token = `${'M'.repeat(24)}.abcdef.${'x'.repeat(30)}`;
  const text = report.build({
    info: { Minecraft: '1.21.11', Folder: 'C:\\Users\\Anna Example\\server', Java: '21.0.5' },
    lines: [
      '[12:00:00 INFO]: Alex[/203.0.113.7:51544] logged in with entity id 1',
      '[12:00:01 INFO]: Done (12.3s)! on [2001:db8:0:0:0:0:0:1]:25565 and fe80::1%eth0',
      '[12:00:02 INFO]: Alex issued server command: /login hunter22',
      '[12:00:03 INFO]: <Alex> my street is secret',
      '[12:00:04 INFO]: friends use best-friends.gl.joinmc.link and custom.example:5000',
      `[12:00:05 WARN]: bad token ${token} password=abc123 mail anna@example.org`,
      '[12:00:06 ERROR]: at java.util.List::add(List.java:5)',
    ],
    secrets: ['custom.example:5000'],
    home: 'C:\\Users\\Anna Example',
  });
  for (const gone of ['203.0.113.7', '2001:db8', 'fe80', 'hunter22', 'my street', 'joinmc', 'custom.example', token, 'abc123', 'anna@', 'Anna']) assert.ok(!text.includes(gone), gone);
  for (const kept of ['1.21.11', '12:00:00', '(12.3s)', 'List::add', 'Alex', 'Folder: ~\\server', 'Java: 21.0.5']) assert.ok(text.includes(kept), kept);
});

test('the Java version is read from the Java itself', () => {
  const home = fs.mkdtempSync(path.join(os.tmpdir(), 'cubora-java-'));
  fs.writeFileSync(path.join(home, 'release'), 'IMPLEMENTOR="x"\nJAVA_VERSION="21.0.5"\n');
  assert.equal(report.javaVersion(path.join(home, 'bin', 'java')), '21.0.5');
  assert.equal(report.javaVersion(path.join(home, 'no', 'where', 'java')), null);
});
