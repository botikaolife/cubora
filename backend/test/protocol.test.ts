import { test } from 'node:test';
import assert from 'node:assert/strict';
import { MAX_FRAME_BYTES, parseFrame } from '../src/protocol.ts';
import { frame, HELLO, PLAYER_UUID } from './helpers.ts';

test('accepts a valid hello', () => {
  const r = parseFrame(frame('hello', HELLO));
  assert.equal(r.ok, true);
});

test('rejects oversized frames', () => {
  const r = parseFrame('x'.repeat(MAX_FRAME_BYTES + 1));
  assert.deepEqual(r.ok === false && r.code, 'too_large');
});

test('rejects invalid JSON and non-objects', () => {
  assert.equal(parseFrame('{nope').ok, false);
  const r = parseFrame('[1,2]');
  assert.equal(r.ok === false && r.code, 'bad_frame');
});

test('rejects wrong protocol version and unknown types', () => {
  const bad = JSON.stringify({ v: 2, type: 'hello', id: crypto.randomUUID(), ts: new Date().toISOString(), data: HELLO });
  const r1 = parseFrame(bad);
  assert.equal(r1.ok === false && r1.code, 'bad_version');
  const r2 = parseFrame(frame('rm_rf'));
  assert.equal(r2.ok === false && r2.code, 'unknown_type');
});

test('requires uuid ids and ISO timestamps', () => {
  const r1 = parseFrame(JSON.stringify({ v: 1, type: 'heartbeat', id: 'abc', ts: new Date().toISOString(), data: {} }));
  assert.equal(r1.ok === false && r1.code, 'bad_message');
  const r2 = parseFrame(JSON.stringify({ v: 1, type: 'heartbeat', id: crypto.randomUUID(), ts: 'yesterday', data: {} }));
  assert.equal(r2.ok === false && r2.code, 'bad_message');
});

test('validates hello fields', () => {
  const r = parseFrame(frame('hello', { plugin_version: '1.0.0' }));
  assert.equal(r.ok, false);
});

test('validates events', () => {
  const ok = parseFrame(
    frame('event', {
      event_id: crypto.randomUUID(),
      event_type: 'player_join',
      payload: { mc_uuid: PLAYER_UUID, username: 'Steve' },
    }),
  );
  assert.equal(ok.ok, true);

  const badType = parseFrame(frame('event', { event_id: crypto.randomUUID(), event_type: 'explode', payload: {} }));
  assert.equal(badType.ok, false);

  const badId = parseFrame(frame('event', { event_id: 'nope', event_type: 'chat', payload: { username: 'a', message: 'b' } }));
  assert.equal(badId.ok, false);

  const badName = parseFrame(
    frame('event', {
      event_id: crypto.randomUUID(),
      event_type: 'player_join',
      payload: { mc_uuid: PLAYER_UUID, username: '<script>' },
    }),
  );
  assert.equal(badName.ok, false);

  const longChat = parseFrame(
    frame('event', {
      event_id: crypto.randomUUID(),
      event_type: 'chat',
      payload: { username: 'Steve', message: 'x'.repeat(513) },
    }),
  );
  assert.equal(longChat.ok, false);
});

test('validates link_code_request and stats_snapshot', () => {
  assert.equal(parseFrame(frame('link_code_request', { mc_uuid: PLAYER_UUID, mc_username: 'Steve' })).ok, true);
  assert.equal(parseFrame(frame('link_code_request', { mc_uuid: 'x', mc_username: 'Steve' })).ok, false);
  assert.equal(parseFrame(frame('stats_snapshot', { online_players: 5, tps: 19.9 })).ok, true);
  assert.equal(parseFrame(frame('stats_snapshot', { online_players: -1 })).ok, false);
});
