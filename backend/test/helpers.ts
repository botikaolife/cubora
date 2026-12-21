import { GatewaySession, Hub, type Outbound } from '../src/gateway.ts';
import { LinkService } from '../src/linking.ts';
import { WindowCounter } from '../src/ratelimit.ts';
import { InMemoryStore } from '../src/store.ts';
import type { Envelope } from '../src/protocol.ts';

export const SERVER_ID = '11111111-aaaa-4aaa-8aaa-111111111111';
export const PLAYER_UUID = '22222222-bbbb-4bbb-8bbb-222222222222';
export const DISCORD_ID = '123456789012345678';

export class FakeSocket implements Outbound {
  sent: Envelope[] = [];
  closed: { code: number; reason: string } | null = null;
  send(message: Envelope): void {
    this.sent.push(message);
  }
  close(code: number, reason: string): void {
    this.closed = { code, reason };
  }
  last(): Envelope {
    const m = this.sent[this.sent.length - 1];
    if (!m) throw new Error('no messages sent');
    return m;
  }
}

export function frame(type: string, data: Record<string, unknown> = {}, id: string = crypto.randomUUID()): string {
  return JSON.stringify({ v: 1, type, id, ts: new Date().toISOString(), data });
}

export const HELLO = { plugin_version: '1.0.0', mc_version: '1.20.4', server_software: 'Paper' };

export function setup(opts: { now?: () => number } = {}) {
  const clock = { t: 1_700_000_000_000 };
  const now = opts.now ?? (() => clock.t);
  const store = new InMemoryStore();
  const linking = new LinkService(store, { now });
  const limiter = new WindowCounter(10_000, now);
  const hub = new Hub(store, now);
  const socket = new FakeSocket();
  const session = new GatewaySession(SERVER_ID, { store, linking, limiter, now }, socket);
  hub.register(session);
  return { clock, now, store, linking, limiter, hub, socket, session };
}
