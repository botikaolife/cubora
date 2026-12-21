// Storage interface used by the gateway and link service. The only implementation today is
// InMemoryStore (tests and local development). A Supabase/PostgreSQL implementation that
// follows supabase/migrations is still to be written.

export interface CredentialRecord {
  id: string;
  server_id: string;
  key_prefix: string;
  key_hash: string;
  expires_at: Date | null;
  revoked_at: Date | null;
}

export interface LinkCodeRecord {
  server_id: string;
  mc_uuid: string;
  mc_username: string;
  code: string;
  expires_at: Date;
  consumed_at: Date | null;
}

export interface ServerInfo {
  plugin_version?: string;
  mc_version?: string;
  server_software?: string;
}

export interface Store {
  findCredentialByPrefix(prefix: string): Promise<CredentialRecord | null>;
  touchCredential(id: string, at: Date): Promise<void>;
  setServerStatus(serverId: string, status: 'online' | 'offline', at: Date, info?: ServerInfo): Promise<void>;
  /** Returns false when (serverId, eventId) was already recorded. */
  recordEvent(serverId: string, eventId: string, eventType: string, payload: Record<string, unknown>): Promise<boolean>;
  upsertPlayer(serverId: string, mcUuid: string, username: string, at: Date): Promise<void>;
  /** Returns false when a live code with the same value already exists. */
  createLinkCode(record: Omit<LinkCodeRecord, 'consumed_at'>): Promise<boolean>;
  /** Marks live codes for this player as consumed (a new code replaces the old one). */
  invalidateCodesFor(mcUuid: string, now: Date): Promise<void>;
  /** Atomically consumes and returns an unexpired, unconsumed code, or null. */
  takeLiveLinkCode(code: string, now: Date): Promise<LinkCodeRecord | null>;
  /** One-to-one: replaces any other link for either the Minecraft or the Discord account. */
  upsertLinkedAccount(mcUuid: string, mcUsername: string, discordUserId: string, serverId: string): Promise<void>;
}

export class InMemoryStore implements Store {
  readonly credentials: CredentialRecord[] = [];
  readonly statuses = new Map<string, 'online' | 'offline'>();
  readonly events = new Set<string>();
  readonly players = new Map<string, { username: string; lastSeen: Date }>();
  readonly codes: LinkCodeRecord[] = [];
  readonly links = new Map<string, { mc_username: string; discord_user_id: string; server_id: string }>();

  async findCredentialByPrefix(prefix: string): Promise<CredentialRecord | null> {
    return this.credentials.find((c) => c.key_prefix === prefix) ?? null;
  }

  async touchCredential(): Promise<void> {}

  async setServerStatus(serverId: string, status: 'online' | 'offline'): Promise<void> {
    this.statuses.set(serverId, status);
  }

  async recordEvent(serverId: string, eventId: string): Promise<boolean> {
    const key = `${serverId}:${eventId}`;
    if (this.events.has(key)) return false;
    this.events.add(key);
    return true;
  }

  async upsertPlayer(serverId: string, mcUuid: string, username: string, at: Date): Promise<void> {
    this.players.set(`${serverId}:${mcUuid}`, { username, lastSeen: at });
  }

  async createLinkCode(record: Omit<LinkCodeRecord, 'consumed_at'>): Promise<boolean> {
    const now = Date.now();
    const clash = this.codes.some(
      (c) => c.code === record.code && c.consumed_at === null && c.expires_at.getTime() > now,
    );
    if (clash) return false;
    this.codes.push({ ...record, consumed_at: null });
    return true;
  }

  async invalidateCodesFor(mcUuid: string, now: Date): Promise<void> {
    for (const c of this.codes) {
      if (c.mc_uuid === mcUuid && c.consumed_at === null) c.consumed_at = now;
    }
  }

  async takeLiveLinkCode(code: string, now: Date): Promise<LinkCodeRecord | null> {
    const found = this.codes.find(
      (c) => c.code === code && c.consumed_at === null && c.expires_at.getTime() > now.getTime(),
    );
    if (!found) return null;
    found.consumed_at = now;
    return found;
  }

  async upsertLinkedAccount(mcUuid: string, mcUsername: string, discordUserId: string, serverId: string): Promise<void> {
    for (const [uuid, link] of this.links) {
      if (link.discord_user_id === discordUserId && uuid !== mcUuid) this.links.delete(uuid);
    }
    this.links.set(mcUuid, { mc_username: mcUsername, discord_user_id: discordUserId, server_id: serverId });
  }
}
