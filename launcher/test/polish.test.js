'use strict';

const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const places = require('../src/main/core/places');
const selfUpdate = require('../src/main/core/self-update');
const worlds = require('../src/main/core/worlds');

test('only an installed Windows or Linux copy updates itself', () => {
  const resources = fs.mkdtempSync(path.join(os.tmpdir(), 'cubora-'));
  assert.equal(selfUpdate.possible({ packaged: false, platform: 'win32' }), false);
  assert.equal(selfUpdate.possible({ packaged: true, platform: 'win32' }), true);
  assert.equal(selfUpdate.possible({ packaged: true, platform: 'win32', windowsStore: true }), false);
  assert.equal(selfUpdate.possible({ packaged: true, platform: 'darwin' }), false);
  assert.equal(selfUpdate.possible({ packaged: true, platform: 'linux', env: { APPIMAGE: '/a.AppImage' } }), true);
  assert.equal(selfUpdate.possible({ packaged: true, platform: 'linux', resources }), false);
  fs.writeFileSync(path.join(resources, 'package-type'), 'deb\n');
  assert.equal(selfUpdate.possible({ packaged: true, platform: 'linux', resources }), true);
  fs.rmSync(resources, { recursive: true });
});

test('offers the synced folders that are there', () => {
  const there = new Set(['G:\\My Drive', 'C:\\Users\\a\\OneDrive']);
  const found = places.synced({ home: 'C:\\Users\\a', platform: 'win32', exists: (folder) => there.has(folder) });
  assert.deepEqual(found, [{ app: 'Google Drive', folder: 'G:\\My Drive' }, { app: 'OneDrive', folder: 'C:\\Users\\a\\OneDrive' }]);
  assert.deepEqual(places.synced({ home: '/home/a', platform: 'linux', exists: () => false }), []);
});

test('a new world takes only the extras that fit its kind', () => {
  const made = (kind, features) => worlds.check({ kind, name: 'One', features }).features;
  assert.deepEqual(made('survival', ['hearts', 'homes', 'hardcore', 'nonsense']), ['hearts', 'homes']);
  assert.deepEqual(made('creative', ['hearts', 'shop', 'homes']), ['homes']);
  assert.equal(made('survival', []), undefined);
});
