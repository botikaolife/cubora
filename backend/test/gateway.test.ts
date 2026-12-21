import { test } from 'node:test';
import assert from 'node:assert/strict';
import { generateKey } from '../src/credentials.ts';
import { authenticate, CLOSE, FRAME_LIMIT, GatewaySession, HEARTBEAT_SECONDS, STALE_AFTER_MS } from '../src/gateway.ts';
import { DISCORD_ID, FakeSocket, frame, HELLO, PLAYER_UUID, SERVER_ID, setup } from './helpers.ts';
import { InMemoryStore } from '../src/store.ts';

test('authenticate accepts a valid key and rejects bad ones', async () => {
  const store = new InMemoryStore();
  const k = generateKey();
  store.credentials.push({ id: 'cred-1', server_id: SERVER_ID, key_prefix: k.prefix, key_hash: k.hash, expires_at: null, revoked_at: null });
  const now = new Date();
  const ok = await authenticate(store, k.key, now);
  assert.deepEqual(ok, { ok: true, serverId: SERVER_ID, credentialId: 'cred-1' });
  assert.equal((await authenticate(store, undefined, now)).ok, false);
  assert.equal((await authenticate(store, generateKey().key, now)).ok, false);
  const tampered = k.key.slice(0, -1) + (k.key.endsWith('a') ? 'b' : 'a');
  assert.equal((await authenticate(store, tampered, now)).ok, false);
  store.credentials[0]!.revoked_at = new Date();
  assert.equal((await authenticate(store, k.key, now)).ok, false);
});

test('hello is acknowledged and marks the server online', async () => {
  const { socket, session, store } = setup();
  const id = crypto.randomUUID();
  await session.handleFrame(frame('hello', HELLO, id));
  assert.equal(socket.last().type, 'hello_ack');
  assert.equal(socket.last().id, id);
  assert.equal(socket.last().data['heartbeat_seconds'], HEARTBEAT_SECONDS);
  assert.equal(store.statuses.get(SERVER_ID), 'online');
  assert.equal(session.state, 'ready');
});

test('anything before hello closes the connection', async () => {
  const { socket, session } = setup();
  await session.handleFrame(frame('heartbeat'));
  assert.equal(socket.closed?.code, CLOSE.PROTOCOL);
});

test('garbage frames close the connection, soft validation errors do not', async () => {
  const a = setup();
  await a.session.handleFrame('{broken');
  assert.equal(a.socket.closed?.code, CLOSE.PROTOCOL);

  const b = setup();
  await b.session.handleFrame(frame('hello', HELLO));
  await b.session.handleFrame(frame('rm_rf'));
  assert.equal(b.socket.last().type, 'error');
  assert.equal(b.socket.closed, null);
});

test('heartbeat is echoed', async () => {
  const { socket, session } = setup();
  await session.handleFrame(frame('hello', HELLO));
  await session.handleFrame(frame('heartbeat'));
  assert.equal(socket.last().type, 'heartbeat');
});

test('events are stored once; replays are acknowledged as duplicates', async () => {
  const { socket, session, store } = setup();
  await session.handleFrame(frame('hello', HELLO));
  const eventId = crypto.randomUUID();
  const join = { event_id: eventId, event_type: 'player_join', payload: { mc_uuid: PLAYER_UUID, username: 'Steve' } };
  await session.handleFrame(frame('event', join));
  assert.equal(socket.last().data['duplicate'], false);
  assert.equal(store.players.get(`${SERVER_ID}:${PLAYER_UUID}`)?.username, 'Steve');
  await session.handleFrame(frame('event', join));
  assert.equal(socket.last().data['duplicate'], true);
  assert.equal(store.events.size, 1);
});

test('link_code_request returns a code that redeems via the hub', async () => {
  const { socket, session, linking, hub } = setup();
  await session.handleFrame(frame('hello', HELLO));
  await session.handleFrame(frame('link_code_request', { mc_uuid: PLAYER_UUID, mc_username: 'Steve' }));
  const reply = socket.last();
  assert.equal(reply.type, 'link_code');
  const code = reply.data['code'] as string;
  const result = await linking.redeem(code, DISCORD_ID);
  assert.equal(result.ok, true);
  if (result.ok) {
    assert.equal(hub.push(result.serverId, 'link_result', { mc_uuid: result.mcUuid, discord_user_id: DISCORD_ID }), true);
    assert.equal(socket.last().type, 'link_result');
  }
});

test('push returns false for servers that are not connected or not ready', async () => {
  const { hub, session } = setup();
  assert.equal(hub.push('00000000-0000-4000-8000-000000000000', 'x', {}), false);
  assert.equal(hub.push(session.serverId, 'x', {}), false); // still awaiting hello
});

test('message floods are cut off', async () => {
  const { socket, session } = setup();
  await session.handleFrame(frame('hello', HELLO));
  for (let i = 0; i < FRAME_LIMIT.max + 5 && socket.closed === null; i++) {
    await session.handleFrame(frame('heartbeat'));
  }
  assert.equal(socket.closed?.code, CLOSE.RATE_LIMITED);
});

test('a newer connection replaces the old one without marking the server offline', async () => {
  const { hub, store, socket, session, now, linking, limiter } = setup();
  await session.handleFrame(frame('hello', HELLO));
  const socket2 = new FakeSocket();
  const session2 = new GatewaySession(SERVER_ID, { store, linking, limiter, now }, socket2);
  hub.register(session2);
  assert.equal(socket.closed?.code, CLOSE.REPLACED);
  await session2.handleFrame(frame('hello', HELLO));
  await hub.release(session); // old socket's close event arrives late
  assert.equal(store.statuses.get(SERVER_ID), 'online');
  await hub.release(session2);
  assert.equal(store.statuses.get(SERVER_ID), 'offline');
});

test('silent connections are closed by the sweep', async () => {
  const { hub, socket, session, clock } = setup();
  await session.handleFrame(frame('hello', HELLO));
  clock.t += STALE_AFTER_MS - 1;
  hub.sweep();
  assert.equal(socket.closed, null);
  clock.t += 2;
  hub.sweep();
  assert.equal(socket.closed?.code, CLOSE.STALE);
});

test('a store failure is reported as an internal error, not a crash', async () => {
  const { socket, session, store } = setup();
  await session.handleFrame(frame('hello', HELLO));
  store.recordEvent = async () => {
    throw new Error('db down');
  };
  await session.handleFrame(
    frame('event', { event_id: crypto.randomUUID(), event_type: 'chat', payload: { username: 'a', message: 'b' } }),
  );
  assert.equal(socket.last().type, 'error');
  assert.equal(socket.last().data['code'], 'internal');
  assert.equal(socket.closed, null);
});
