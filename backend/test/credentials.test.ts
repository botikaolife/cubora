import { test } from 'node:test';
import assert from 'node:assert/strict';
import { generateKey, parseKey, verifyKey } from '../src/credentials.ts';

const now = new Date('2026-12-08T12:00:00Z');

test('generated keys parse and verify', () => {
  const k = generateKey();
  assert.match(k.key, /^mc_[0-9a-f]{12}_[A-Za-z0-9_-]{32}$/);
  assert.equal(parseKey(k.key)?.prefix, k.prefix);
  assert.equal(verifyKey(k.key, { key_hash: k.hash, expires_at: null, revoked_at: null }, now), true);
});

test('keys are unique', () => {
  assert.notEqual(generateKey().key, generateKey().key);
});

test('rejects a wrong secret, malformed keys, revoked and expired keys', () => {
  const k = generateKey();
  const other = generateKey();
  const stored = { key_hash: k.hash, expires_at: null, revoked_at: null };
  assert.equal(verifyKey(other.key, stored, now), false);
  assert.equal(verifyKey('not-a-key', stored, now), false);
  assert.equal(verifyKey(k.key, { ...stored, revoked_at: new Date('2026-01-01') }, now), false);
  assert.equal(verifyKey(k.key, { ...stored, expires_at: new Date('2026-12-08T11:59:59Z') }, now), false);
  assert.equal(verifyKey(k.key, { ...stored, expires_at: new Date('2026-12-09T00:00:00Z') }, now), true);
});

test('the stored hash is not the secret', () => {
  const k = generateKey();
  assert.ok(!k.key.includes(k.hash));
  assert.ok(!k.hash.includes(parseKey(k.key)!.secret));
});
