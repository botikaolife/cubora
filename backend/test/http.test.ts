import { test, before, after } from 'node:test';
import assert from 'node:assert/strict';
import { createServer, type Server } from 'node:http';
import type { AddressInfo } from 'node:net';
import { createHttpHandler } from '../src/http.ts';
import { DISCORD_ID, frame, HELLO, PLAYER_UUID, setup } from './helpers.ts';

const TOKEN = 'a'.repeat(40);
let server: Server;
let base = '';
const ctx = setup();

before(async () => {
  server = createServer(createHttpHandler({ linking: ctx.linking, hub: ctx.hub, internalToken: TOKEN }));
  await new Promise<void>((resolve) => server.listen(0, '127.0.0.1', resolve));
  base = `http://127.0.0.1:${(server.address() as AddressInfo).port}`;
  await ctx.session.handleFrame(frame('hello', HELLO));
});

after(() => {
  server.close();
});

function redeem(body: unknown, token: string | null = TOKEN): Promise<Response> {
  return fetch(`${base}/internal/link/redeem`, {
    method: 'POST',
    headers: { 'content-type': 'application/json', ...(token ? { authorization: `Bearer ${token}` } : {}) },
    body: typeof body === 'string' ? body : JSON.stringify(body),
  });
}

test('healthz', async () => {
  const res = await fetch(`${base}/healthz`);
  assert.equal(res.status, 200);
  assert.deepEqual(await res.json(), { status: 'ok' });
});

test('unknown routes return 404', async () => {
  assert.equal((await fetch(`${base}/nope`)).status, 404);
});

test('redeem requires the internal token', async () => {
  assert.equal((await redeem({ code: '123456', discord_user_id: DISCORD_ID }, null)).status, 401);
  assert.equal((await redeem({ code: '123456', discord_user_id: DISCORD_ID }, 'wrong')).status, 401);
});

test('redeem validates the body', async () => {
  assert.equal((await redeem('not json')).status, 400);
  assert.equal((await redeem({ code: 123 })).status, 400);
  assert.equal((await redeem({ code: 'abc', discord_user_id: DISCORD_ID })).status, 400);
  const big = await redeem({ code: '123456', discord_user_id: DISCORD_ID, pad: 'x'.repeat(5000) });
  assert.equal(big.status, 413);
});

test('redeem links the account and notifies the plugin', async () => {
  const { code } = await ctx.linking.requestCode(ctx.session.serverId, PLAYER_UUID, 'Steve');
  const res = await redeem({ code, discord_user_id: DISCORD_ID });
  assert.equal(res.status, 200);
  const body = (await res.json()) as Record<string, unknown>;
  assert.equal(body['mc_username'], 'Steve');
  assert.equal(body['plugin_notified'], true);
  assert.equal(ctx.socket.last().type, 'link_result');
  assert.equal(ctx.socket.last().data['discord_user_id'], DISCORD_ID);
});

test('a wrong code is 404 and repeated failures become 429', async () => {
  const user = '555555555555555555';
  for (let i = 0; i < 5; i++) {
    assert.equal((await redeem({ code: '000000', discord_user_id: user })).status, 404);
  }
  assert.equal((await redeem({ code: '000000', discord_user_id: user })).status, 429);
});
