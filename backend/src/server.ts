// Process entry point. NOTE: the WebSocket transport below depends on the `ws` package and has
// not been exercised in CI yet; the protocol, gateway, linking and HTTP logic it wires together
// are covered by unit tests. Storage is in-memory until the PostgreSQL store exists, so this is
// for local development only.
import { createServer } from 'node:http';
import type { RawData } from 'ws';
import { WebSocketServer } from 'ws';
import { generateKey } from './credentials.ts';
import { authenticate, FRAME_LIMIT, GatewaySession, Hub, CLOSE } from './gateway.ts';
import { createHttpHandler } from './http.ts';
import { LinkService } from './linking.ts';
import { MAX_FRAME_BYTES } from './protocol.ts';
import { WindowCounter } from './ratelimit.ts';
import { InMemoryStore } from './store.ts';

const internalToken = process.env['INTERNAL_API_TOKEN'] ?? '';
if (internalToken.length < 32) {
  console.error('INTERNAL_API_TOKEN must be set to at least 32 characters (openssl rand -hex 32).');
  process.exit(1);
}
const port = Number(process.env['PORT'] ?? 8080);

const store = new InMemoryStore();
console.warn('Using the in-memory store: all data is lost on restart. Development only.');

if (process.env['MINECORD_DEV_SEED'] === '1') {
  const key = generateKey();
  const serverId = crypto.randomUUID();
  store.credentials.push({
    id: crypto.randomUUID(),
    server_id: serverId,
    key_prefix: key.prefix,
    key_hash: key.hash,
    expires_at: null,
    revoked_at: null,
  });
  console.log(`Dev server ${serverId}\nDev plugin key (shown once): ${key.key}`);
}

const now = (): number => Date.now();
const linking = new LinkService(store, { now });
const hub = new Hub(store, now);
const limiter = new WindowCounter(FRAME_LIMIT.windowMs, now);

const httpServer = createServer(createHttpHandler({ linking, hub, internalToken }));
const wss = new WebSocketServer({ noServer: true, maxPayload: MAX_FRAME_BYTES });

function rawToBuffer(data: RawData): Buffer {
  if (Array.isArray(data)) return Buffer.concat(data);
  if (data instanceof ArrayBuffer) return Buffer.from(data);
  return data;
}

httpServer.on('upgrade', (req, socket, head) => {
  void (async () => {
    const path = (req.url ?? '').split('?')[0];
    const bearer = /^Bearer (.+)$/.exec(req.headers.authorization ?? '')?.[1];
    const auth = path === '/v1/plugin' ? await authenticate(store, bearer, new Date(now())) : { ok: false as const };
    if (!auth.ok) {
      socket.write('HTTP/1.1 401 Unauthorized\r\nConnection: close\r\n\r\n');
      socket.destroy();
      return;
    }
    wss.handleUpgrade(req, socket, head, (ws) => {
      const session = new GatewaySession(auth.serverId, { store, linking, limiter, now }, {
        send: (message) => ws.send(JSON.stringify(message)),
        close: (code, reason) => ws.close(code, reason),
      });
      hub.register(session);
      ws.on('message', (data, isBinary) => {
        if (isBinary) {
          session.close(CLOSE.PROTOCOL, 'binary frames are not supported');
          return;
        }
        void session.handleFrame(rawToBuffer(data));
      });
      ws.on('close', () => void hub.release(session));
      ws.on('error', () => ws.terminate());
    });
  })().catch(() => socket.destroy());
});

setInterval(() => hub.sweep(), 30_000).unref();
httpServer.listen(port, () => console.log(`Minecord backend listening on :${port}`));
