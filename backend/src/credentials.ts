import { createHash, randomBytes, timingSafeEqual } from 'node:crypto';

// Plugin credential format: mc_<12 hex>_<32 url-safe chars>
// The prefix is stored in the clear for lookup; only a SHA-256 of the secret is stored.
// The secret is 192 random bits, so a fast hash is appropriate (no password-style stretching needed).

const KEY_RE = /^(mc_[0-9a-f]{12})_([A-Za-z0-9_-]{32})$/;

export interface GeneratedKey {
  key: string; // shown to the owner exactly once
  prefix: string;
  hash: string;
}

export interface StoredCredential {
  key_hash: string;
  expires_at: Date | null;
  revoked_at: Date | null;
}

function hashSecret(secret: string): string {
  return createHash('sha256').update(secret, 'utf8').digest('hex');
}

export function generateKey(): GeneratedKey {
  const prefix = `mc_${randomBytes(6).toString('hex')}`;
  const secret = randomBytes(24).toString('base64url');
  return { key: `${prefix}_${secret}`, prefix, hash: hashSecret(secret) };
}

export function parseKey(key: string): { prefix: string; secret: string } | null {
  const match = KEY_RE.exec(key);
  if (!match) return null;
  return { prefix: match[1] as string, secret: match[2] as string };
}

export function verifyKey(key: string, stored: StoredCredential, now: Date): boolean {
  const parsed = parseKey(key);
  if (!parsed) return false;
  if (stored.revoked_at !== null) return false;
  if (stored.expires_at !== null && stored.expires_at.getTime() <= now.getTime()) return false;
  const given = Buffer.from(hashSecret(parsed.secret), 'hex');
  const expected = Buffer.from(stored.key_hash, 'hex');
  return given.length === expected.length && timingSafeEqual(given, expected);
}
