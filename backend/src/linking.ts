import { randomInt } from 'node:crypto';
import { SNOWFLAKE_RE } from './protocol.ts';
import { WindowCounter } from './ratelimit.ts';
import type { Store } from './store.ts';

export const CODE_TTL_MS = 5 * 60 * 1000;
export const MAX_FAILURES = 5;
export const FAILURE_WINDOW_MS = 10 * 60 * 1000;

export type RedeemResult =
  | { ok: true; serverId: string; mcUuid: string; mcUsername: string }
  | { ok: false; reason: 'rate_limited' | 'invalid_code' | 'invalid_request' };

export interface LinkServiceOptions {
  now?: () => number;
  randomCode?: () => string;
}

export class LinkService {
  private readonly store: Store;
  private readonly now: () => number;
  private readonly randomCode: () => string;
  private readonly failures: WindowCounter;

  constructor(store: Store, options: LinkServiceOptions = {}) {
    this.store = store;
    this.now = options.now ?? Date.now;
    this.randomCode = options.randomCode ?? (() => String(randomInt(0, 1_000_000)).padStart(6, '0'));
    this.failures = new WindowCounter(FAILURE_WINDOW_MS, this.now);
  }

  async requestCode(serverId: string, mcUuid: string, mcUsername: string): Promise<{ code: string; expiresInSeconds: number }> {
    const nowDate = new Date(this.now());
    await this.store.invalidateCodesFor(mcUuid, nowDate);
    for (let attempt = 0; attempt < 20; attempt++) {
      const code = this.randomCode();
      const created = await this.store.createLinkCode({
        server_id: serverId,
        mc_uuid: mcUuid,
        mc_username: mcUsername,
        code,
        expires_at: new Date(this.now() + CODE_TTL_MS),
      });
      if (created) return { code, expiresInSeconds: CODE_TTL_MS / 1000 };
    }
    throw new Error('could not allocate a unique link code');
  }

  async redeem(code: string, discordUserId: string): Promise<RedeemResult> {
    if (!/^[0-9]{6}$/.test(code) || !SNOWFLAKE_RE.test(discordUserId)) {
      return { ok: false, reason: 'invalid_request' };
    }
    if (this.failures.count(discordUserId) >= MAX_FAILURES) {
      return { ok: false, reason: 'rate_limited' };
    }
    const record = await this.store.takeLiveLinkCode(code, new Date(this.now()));
    if (!record) {
      this.failures.hit(discordUserId);
      return { ok: false, reason: 'invalid_code' };
    }
    this.failures.reset(discordUserId);
    await this.store.upsertLinkedAccount(record.mc_uuid, record.mc_username, discordUserId, record.server_id);
    return { ok: true, serverId: record.server_id, mcUuid: record.mc_uuid, mcUsername: record.mc_username };
  }
}
