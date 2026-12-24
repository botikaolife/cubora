'use strict';

const test = require('node:test');
const assert = require('node:assert/strict');
const { storeVersion } = require('../tools/store-version');

test('Store numbers go up with every release', () => {
  const versions = ['1.0.0-beta.2', '1.0.0-beta.10', '1.0.0', '1.0.1-beta.1', '1.0.1', '1.1.0-beta.1', '2.0.0'];
  const numbers = versions.map(storeVersion);
  assert.deepEqual(numbers, ['1.0.2.0', '1.0.10.0', '1.0.99.0', '1.0.101.0', '1.0.199.0', '1.1.1.0', '2.0.99.0']);
  assert.throws(() => storeVersion('1.0.0-beta.99'));
  assert.throws(() => storeVersion('nightly'));
});
