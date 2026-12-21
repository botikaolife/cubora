import { createHash, timingSafeEqual } from 'node:crypto';
import type { IncomingMessage, ServerResponse } from 'node:http';
import type { Hub } from './gateway.ts';
import type { LinkService } from './linking.ts';

const MAX_BODY_BYTES = 4 * 1024;

export interface HttpDeps {
  linking: LinkService;
  hub: Hub;
  internalToken: string;
}

function json(res: ServerResponse, status: number, body: Record<string, unknown>): void {
  const text = JSON.stringify(body);
  res.writeHead(status, { 'content-type': 'application/json', 'content-length': Buffer.byteLength(text) });
  res.end(text);
}

function tokenMatches(given: string | undefined, expected: string): boolean {
  if (!given || expected.length === 0) return false;
  const a = createHash('sha256').update(given).digest();
  const b = createHash('sha256').update(expected).digest();
  return timingSafeEqual(a, b);
}

async function readBody(req: IncomingMessage): Promise<string | null> {
  const chunks: Buffer[] = [];
  let size = 0;
  for await (const chunk of req) {
    const buf = chunk as Buffer;
    size += buf.length;
    if (size > MAX_BODY_BYTES) return null;
    chunks.push(buf);
  }
  return Buffer.concat(chunks).toString('utf8');
}

export function createHttpHandler(deps: HttpDeps): (req: IncomingMessage, res: ServerResponse) => void {
  return (req, res) => {
    handle(deps, req, res).catch(() => {
      if (!res.headersSent) json(res, 500, { error: 'internal' });
      else res.end();
    });
  };
}

async function handle(deps: HttpDeps, req: IncomingMessage, res: ServerResponse): Promise<void> {
  const path = (req.url ?? '/').split('?')[0];

  if (req.method === 'GET' && path === '/healthz') {
    json(res, 200, { status: 'ok' });
    return;
  }

  if (req.method === 'POST' && path === '/internal/link/redeem') {
    const bearer = /^Bearer (.+)$/.exec(req.headers.authorization ?? '')?.[1];
    if (!tokenMatches(bearer, deps.internalToken)) {
      json(res, 401, { error: 'unauthorized' });
      return;
    }
    const body = await readBody(req);
    if (body === null) {
      json(res, 413, { error: 'body_too_large' });
      return;
    }
    let parsed: unknown;
    try {
      parsed = JSON.parse(body);
    } catch {
      json(res, 400, { error: 'invalid_json' });
      return;
    }
    const code = (parsed as { code?: unknown } | null)?.code;
    const discordUserId = (parsed as { discord_user_id?: unknown } | null)?.discord_user_id;
    if (typeof code !== 'string' || typeof discordUserId !== 'string') {
      json(res, 400, { error: 'invalid_request' });
      return;
    }

    const result = await deps.linking.redeem(code, discordUserId);
    if (!result.ok) {
      const status = result.reason === 'rate_limited' ? 429 : result.reason === 'invalid_code' ? 404 : 400;
      json(res, status, { error: result.reason });
      return;
    }
    const notified = deps.hub.push(result.serverId, 'link_result', {
      mc_uuid: result.mcUuid,
      mc_username: result.mcUsername,
      discord_user_id: discordUserId,
    });
    json(res, 200, { ok: true, mc_uuid: result.mcUuid, mc_username: result.mcUsername, plugin_notified: notified });
    return;
  }

  json(res, 404, { error: 'not_found' });
}
