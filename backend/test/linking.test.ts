import { test } from 'node:test';
import assert from 'node:assert/strict';
import { CODE_TTL_MS, LinkService, MAX_FAILURES } from '../src/linking.ts';
import { InMemoryStore } from '../src/store.ts';
import { DISCORD_ID, PLAYER_UUID, SERVER_ID } from './helpers.ts';

function make() {
  const clock = { t: 1_700_000_000_000 };
  const store = new InMemoryStore();
  const svc = new LinkService(store, { now: () => clock.t });
  return { clock, store, svc };
}

test('request then redeem links the accounts', async () => {
  const { store, svc } = make();
  const { code, expiresInSeconds } = await svc.requestCode(SERVER_ID, PLAYER_UUID, 'Steve');
  assert.match(code, /^[0-9]{6}$/);
  assert.equal(expiresInSeconds, 300);
  const r = await svc.redeem(code, DISCORD_ID);
  assert.deepEqual(r, { ok: true, serverId: SERVER_ID, mcUuid: PLAYER_UUID, mcUsername: 'Steve' });
  assert.equal(store.links.get(PLAYER_UUID)?.discord_user_id, DISCORD_ID);
});

test('a code works only once', async () => {
  const { svc } = make();
  const { code } = await svc.requestCode(SERVER_ID, PLAYER_UUID, 'Steve');
  assert.equal((await svc.redeem(code, DISCORD_ID)).ok, true);
  const again = await svc.redeem(code, DISCORD_ID);
  assert.equal(again.ok === false && again.reason, 'invalid_code');
});

test('codes expire after 5 minutes', async () => {
  const { clock, svc } = make();
  const { code } = await svc.requestCode(SERVER_ID, PLAYER_UUID, 'Steve');
  clock.t += CODE_TTL_MS + 1;
  const r = await svc.redeem(code, DISCORD_ID);
  assert.equal(r.ok === false && r.reason, 'invalid_code');
});

test('a new code replaces the previous one for the same player', async () => {
  let n = 0;
  const store = new InMemoryStore();
  const svc = new LinkService(store, { randomCode: () => String(100000 + n++) });
  const first = await svc.requestCode(SERVER_ID, PLAYER_UUID, 'Steve');
  const second = await svc.requestCode(SERVER_ID, PLAYER_UUID, 'Steve');
  assert.notEqual(first.code, second.code);
  const old = await svc.redeem(first.code, DISCORD_ID);
  assert.equal(old.ok, false);
  assert.equal((await svc.redeem(second.code, DISCORD_ID)).ok, true);
});

test('code collisions are retried', async () => {
  const seq = ['111111', '111111', '222222'];
  const store = new InMemoryStore();
  const svc = new LinkService(store, { randomCode: () => seq.shift() ?? '999999' });
  const a = await svc.requestCode(SERVER_ID, PLAYER_UUID, 'Steve');
  const b = await svc.requestCode(SERVER_ID, '33333333-cccc-4ccc-8ccc-333333333333', 'Alex');
  assert.equal(a.code, '111111');
  assert.equal(b.code, '222222');
});

test('failed attempts are rate limited per Discord user, and recover after the window', async () => {
  const { clock, svc } = make();
  await svc.requestCode(SERVER_ID, PLAYER_UUID, 'Steve');
  for (let i = 0; i < MAX_FAILURES; i++) {
    const r = await svc.redeem('000000', DISCORD_ID);
    assert.equal(r.ok === false && r.reason, 'invalid_code');
  }
  const blocked = await svc.redeem('000000', DISCORD_ID);
  assert.equal(blocked.ok === false && blocked.reason, 'rate_limited');
  // another Discord user is unaffected
  const other = await svc.redeem('000000', '987654321098765432');
  assert.equal(other.ok === false && other.reason, 'invalid_code');
  clock.t += 10 * 60 * 1000 + 1;
  const after = await svc.redeem('000000', DISCORD_ID);
  assert.equal(after.ok === false && after.reason, 'invalid_code');
});

test('malformed input is rejected without counting as a failure', async () => {
  const { svc } = make();
  assert.equal((await svc.redeem('abc', DISCORD_ID)).ok, false);
  assert.equal((await svc.redeem('123456', 'not-a-snowflake')).ok, false);
  const r = await svc.redeem('abc', DISCORD_ID);
  assert.equal(r.ok === false && r.reason, 'invalid_request');
});

test('linking is one-to-one on the Discord side', async () => {
  const { store, svc } = make();
  const other = '44444444-dddd-4ddd-8ddd-444444444444';
  const a = await svc.requestCode(SERVER_ID, PLAYER_UUID, 'Steve');
  await svc.redeem(a.code, DISCORD_ID);
  const b = await svc.requestCode(SERVER_ID, other, 'Alex');
  await svc.redeem(b.code, DISCORD_ID);
  assert.equal(store.links.has(PLAYER_UUID), false);
  assert.equal(store.links.get(other)?.discord_user_id, DISCORD_ID);
});
