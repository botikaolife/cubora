// Wire protocol v1 between the Minecraft plugin and the backend. See docs/PROTOCOL.md.

export const PROTOCOL_VERSION = 1;
export const MAX_FRAME_BYTES = 64 * 1024;

export const UUID_RE = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
export const SNOWFLAKE_RE = /^[0-9]{15,20}$/;
export const MC_NAME_RE = /^[A-Za-z0-9_.]{1,32}$/;

export const INBOUND_TYPES = [
  'hello',
  'heartbeat',
  'event',
  'link_code_request',
  'command_result',
  'stats_snapshot',
] as const;
export type InboundType = (typeof INBOUND_TYPES)[number];

export const EVENT_TYPES = ['player_join', 'player_quit', 'chat', 'death', 'advancement'] as const;
export type EventType = (typeof EVENT_TYPES)[number];

export interface Envelope<T extends string = string> {
  v: 1;
  type: T;
  id: string;
  ts: string;
  data: Record<string, unknown>;
}

export type ParseErrorCode = 'bad_frame' | 'too_large' | 'bad_version' | 'unknown_type' | 'bad_message';

export type Parsed =
  | { ok: true; msg: Envelope<InboundType> }
  | { ok: false; code: ParseErrorCode; message: string };

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null && !Array.isArray(value);
}

function str(data: Record<string, unknown>, key: string, min: number, max: number): string | null {
  const value = data[key];
  if (typeof value !== 'string' || value.length < min || value.length > max) return null;
  return value;
}

/** Returns an error message, or null when the data section is valid for the type. */
function validateData(type: InboundType, data: Record<string, unknown>): string | null {
  switch (type) {
    case 'hello':
      if (str(data, 'plugin_version', 1, 32) === null) return 'plugin_version must be 1-32 chars';
      if (str(data, 'mc_version', 1, 32) === null) return 'mc_version must be 1-32 chars';
      if (str(data, 'server_software', 1, 64) === null) return 'server_software must be 1-64 chars';
      return null;
    case 'heartbeat':
      return null;
    case 'event': {
      const eventId = data['event_id'];
      if (typeof eventId !== 'string' || !UUID_RE.test(eventId)) return 'event_id must be a UUID';
      const eventType = data['event_type'];
      if (typeof eventType !== 'string' || !(EVENT_TYPES as readonly string[]).includes(eventType)) {
        return 'unknown event_type';
      }
      const payload = data['payload'];
      if (!isRecord(payload)) return 'payload must be an object';
      if (eventType === 'player_join' || eventType === 'player_quit') {
        const uuid = payload['mc_uuid'];
        if (typeof uuid !== 'string' || !UUID_RE.test(uuid)) return 'payload.mc_uuid must be a UUID';
        const name = payload['username'];
        if (typeof name !== 'string' || !MC_NAME_RE.test(name)) return 'payload.username is invalid';
      } else {
        if (str(payload, 'username', 1, 32) === null) return 'payload.username must be 1-32 chars';
        if (str(payload, 'message', 1, 512) === null) return 'payload.message must be 1-512 chars';
      }
      return null;
    }
    case 'link_code_request': {
      const uuid = data['mc_uuid'];
      if (typeof uuid !== 'string' || !UUID_RE.test(uuid)) return 'mc_uuid must be a UUID';
      const name = data['mc_username'];
      if (typeof name !== 'string' || !MC_NAME_RE.test(name)) return 'mc_username is invalid';
      return null;
    }
    case 'command_result': {
      const id = data['command_id'];
      if (typeof id !== 'string' || !UUID_RE.test(id)) return 'command_id must be a UUID';
      if (typeof data['ok'] !== 'boolean') return 'ok must be a boolean';
      return null;
    }
    case 'stats_snapshot': {
      const online = data['online_players'];
      if (typeof online !== 'number' || !Number.isInteger(online) || online < 0 || online > 100_000) {
        return 'online_players must be an integer 0-100000';
      }
      const tps = data['tps'];
      if (tps !== undefined && (typeof tps !== 'number' || tps < 0 || tps > 25)) return 'tps must be 0-25';
      return null;
    }
  }
}

export function parseFrame(raw: string | Buffer): Parsed {
  const size = typeof raw === 'string' ? Buffer.byteLength(raw, 'utf8') : raw.length;
  if (size > MAX_FRAME_BYTES) return { ok: false, code: 'too_large', message: 'frame too large' };

  let json: unknown;
  try {
    json = JSON.parse(typeof raw === 'string' ? raw : raw.toString('utf8'));
  } catch {
    return { ok: false, code: 'bad_frame', message: 'frame is not valid JSON' };
  }
  if (!isRecord(json)) return { ok: false, code: 'bad_frame', message: 'frame must be a JSON object' };
  if (json['v'] !== PROTOCOL_VERSION) return { ok: false, code: 'bad_version', message: 'unsupported protocol version' };

  const type = json['type'];
  if (typeof type !== 'string' || !(INBOUND_TYPES as readonly string[]).includes(type)) {
    return { ok: false, code: 'unknown_type', message: 'unknown message type' };
  }
  const id = json['id'];
  if (typeof id !== 'string' || !UUID_RE.test(id)) return { ok: false, code: 'bad_message', message: 'id must be a UUID' };
  const ts = json['ts'];
  if (typeof ts !== 'string' || Number.isNaN(Date.parse(ts))) {
    return { ok: false, code: 'bad_message', message: 'ts must be an ISO-8601 timestamp' };
  }
  const data = json['data'] === undefined ? {} : json['data'];
  if (!isRecord(data)) return { ok: false, code: 'bad_message', message: 'data must be an object' };

  const problem = validateData(type as InboundType, data);
  if (problem !== null) return { ok: false, code: 'bad_message', message: problem };

  return { ok: true, msg: { v: 1, type: type as InboundType, id, ts, data } };
}

export function makeMessage(type: string, data: Record<string, unknown>, id?: string): Envelope {
  return { v: 1, type, id: id ?? crypto.randomUUID(), ts: new Date().toISOString(), data };
}
