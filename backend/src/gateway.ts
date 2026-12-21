import { makeMessage, parseFrame, type Envelope } from './protocol.ts';
import { parseKey, verifyKey } from './credentials.ts';
import type { LinkService } from './linking.ts';
import { WindowCounter } from './ratelimit.ts';
import type { Store } from './store.ts';

export const HEARTBEAT_SECONDS = 30;
export const STALE_AFTER_MS = HEARTBEAT_SECONDS * 3 * 1000;
export const FRAME_LIMIT = { max: 300, windowMs: 10_000 };

// Application-specific WebSocket close codes (4000-4999).
export const CLOSE = {
  UNAUTHORIZED: 4001,
  PROTOCOL: 4002,
  RATE_LIMITED: 4003,
  REPLACED: 4009,
  STALE: 4010,
} as const;

export interface Outbound {
  send(message: Envelope): void;
  close(code: number, reason: string): void;
}

export type AuthResult = { ok: true; serverId: string; credentialId: string } | { ok: false };

export async function authenticate(store: Store, bearer: string | undefined, now: Date): Promise<AuthResult> {
  if (!bearer) return { ok: false };
  const parsed = parseKey(bearer);
  if (!parsed) return { ok: false };
  const record = await store.findCredentialByPrefix(parsed.prefix);
  if (!record || !verifyKey(bearer, record, now)) return { ok: false };
  await store.touchCredential(record.id, now);
  return { ok: true, serverId: record.server_id, credentialId: record.id };
}

export interface SessionDeps {
  store: Store;
  linking: LinkService;
  limiter: WindowCounter;
  now: () => number;
}

export class GatewaySession {
  readonly serverId: string;
  state: 'awaiting_hello' | 'ready' | 'closed' = 'awaiting_hello';
  lastSeen: number;
  private readonly deps: SessionDeps;
  private readonly out: Outbound;

  constructor(serverId: string, deps: SessionDeps, out: Outbound) {
    this.serverId = serverId;
    this.deps = deps;
    this.out = out;
    this.lastSeen = deps.now();
  }

  send(type: string, data: Record<string, unknown>, id?: string): void {
    if (this.state !== 'closed') this.out.send(makeMessage(type, data, id));
  }

  close(code: number, reason: string): void {
    if (this.state === 'closed') return;
    this.state = 'closed';
    this.out.close(code, reason);
  }

  private fail(code: string, message: string, closeWith?: number): void {
    this.send('error', { code, message });
    if (closeWith !== undefined) this.close(closeWith, message);
  }

  /** Handles one raw frame. Never throws: internal errors are reported as `internal` errors. */
  async handleFrame(raw: string | Buffer): Promise<void> {
    if (this.state === 'closed') return;
    this.lastSeen = this.deps.now();

    if (this.deps.limiter.hit(this.serverId) > FRAME_LIMIT.max) {
      this.fail('rate_limited', 'too many messages', CLOSE.RATE_LIMITED);
      return;
    }

    const parsed = parseFrame(raw);
    if (!parsed.ok) {
      const fatal = parsed.code === 'too_large' || parsed.code === 'bad_frame' || parsed.code === 'bad_version';
      this.fail(parsed.code, parsed.message, fatal ? CLOSE.PROTOCOL : undefined);
      return;
    }
    const msg = parsed.msg;

    if (this.state === 'awaiting_hello' && msg.type !== 'hello') {
      this.fail('bad_message', 'hello must be the first message', CLOSE.PROTOCOL);
      return;
    }

    try {
      await this.dispatch(msg);
    } catch {
      this.fail('internal', 'internal error');
    }
  }

  private async dispatch(msg: Envelope): Promise<void> {
    const data = msg.data;
    switch (msg.type) {
      case 'hello': {
        if (this.state === 'ready') {
          this.fail('bad_message', 'already said hello');
          return;
        }
        this.state = 'ready';
        await this.deps.store.setServerStatus(this.serverId, 'online', new Date(this.deps.now()), {
          plugin_version: data['plugin_version'] as string,
          mc_version: data['mc_version'] as string,
          server_software: data['server_software'] as string,
        });
        this.send('hello_ack', { server_id: this.serverId, heartbeat_seconds: HEARTBEAT_SECONDS }, msg.id);
        return;
      }
      case 'heartbeat':
        this.send('heartbeat', {}, msg.id);
        return;
      case 'event': {
        const eventId = data['event_id'] as string;
        const eventType = data['event_type'] as string;
        const payload = data['payload'] as Record<string, unknown>;
        const fresh = await this.deps.store.recordEvent(this.serverId, eventId, eventType, payload);
        if (fresh && (eventType === 'player_join' || eventType === 'player_quit')) {
          await this.deps.store.upsertPlayer(
            this.serverId,
            payload['mc_uuid'] as string,
            payload['username'] as string,
            new Date(this.deps.now()),
          );
        }
        this.send('ack', { duplicate: !fresh }, msg.id);
        return;
      }
      case 'link_code_request': {
        const mcUuid = data['mc_uuid'] as string;
        const username = data['mc_username'] as string;
        await this.deps.store.upsertPlayer(this.serverId, mcUuid, username, new Date(this.deps.now()));
        const { code, expiresInSeconds } = await this.deps.linking.requestCode(this.serverId, mcUuid, username);
        this.send('link_code', { code, expires_in_seconds: expiresInSeconds }, msg.id);
        return;
      }
      case 'command_result':
      case 'stats_snapshot':
        // Accepted and acknowledged; persistence for these arrives with the command and stats features.
        this.send('ack', {}, msg.id);
        return;
      default:
        this.fail('unknown_type', 'unknown message type');
    }
  }
}

/** Tracks the single live session per server and pushes backend-initiated messages. */
export class Hub {
  private readonly sessions = new Map<string, GatewaySession>();
  private readonly store: Store;
  private readonly now: () => number;

  constructor(store: Store, now: () => number = Date.now) {
    this.store = store;
    this.now = now;
  }

  register(session: GatewaySession): void {
    const previous = this.sessions.get(session.serverId);
    this.sessions.set(session.serverId, session);
    if (previous) previous.close(CLOSE.REPLACED, 'replaced by a newer connection');
  }

  /** Call when a socket closes. Marks the server offline only if this was still its live session. */
  async release(session: GatewaySession): Promise<void> {
    session.state = 'closed';
    if (this.sessions.get(session.serverId) === session) {
      this.sessions.delete(session.serverId);
      await this.store.setServerStatus(session.serverId, 'offline', new Date(this.now()));
    }
  }

  /** Sends a message to a server's live session. Returns false when it is not connected. */
  push(serverId: string, type: string, data: Record<string, unknown>): boolean {
    const session = this.sessions.get(serverId);
    if (!session || session.state !== 'ready') return false;
    session.send(type, data);
    return true;
  }

  sweep(): void {
    const cutoff = this.now() - STALE_AFTER_MS;
    for (const session of this.sessions.values()) {
      if (session.lastSeen < cutoff) session.close(CLOSE.STALE, 'heartbeat timeout');
    }
  }
}
