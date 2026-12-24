'use strict';

/**
 * Signing in with Google, in the user's own browser. The launcher only asks for "drive.file": it can reach the files it
 * made or the user picked for it, and nothing else in their Drive.
 */

const crypto = require('node:crypto');
const http = require('node:http');
const sources = require('./sources');
const { UserError, request } = require('./net');

const SCOPE = 'https://www.googleapis.com/auth/drive.file';
const WAIT_MS = 10 * 60_000;
const DONE = '<!DOCTYPE html><meta charset="utf-8"><title>Cubora Launcher</title><body style="font:18px system-ui;padding:15vh 20px;text-align:center">You can close this page and go back to the Cubora Launcher.';

class Google {
  /**
   * @param {{ client: { id?: string, secret?: string }, store: object, protect: (text: string) => string,
   *   reveal: (text: string) => string, openPage: (url: string) => void }} options client: how Google knows this app
   */
  constructor({ client, store, protect, reveal, openPage }) {
    Object.assign(this, { client: client || {}, store, protect, reveal, openPage });
    this.access = null; // { token, until }
    this.waiting = null;
  }

  /** Google sign-in needs an app registration, which a build of the launcher can be without. */
  get offered() {
    return Boolean(this.client.id);
  }

  get account() {
    return this.store.data.google?.account || null;
  }

  /** Opens the sign-in page. With `files`, the user also picks these there, which is how shared files become readable. */
  async signIn(files = []) {
    if (!this.offered) throw new UserError('This launcher was built without Google sign-in. Use a shared folder instead.');
    this.cancel();
    const verifier = crypto.randomBytes(48).toString('base64url');
    const state = crypto.randomBytes(16).toString('base64url');
    const { address, answer } = await this.listen(state);
    this.openPage(`${sources.googleSignIn}?${new URLSearchParams({
      client_id: this.client.id, redirect_uri: address, response_type: 'code', scope: SCOPE, access_type: 'offline', prompt: 'consent', state,
      code_challenge: crypto.createHash('sha256').update(verifier).digest('base64url'), code_challenge_method: 'S256',
      ...(files.length ? { trigger_onepick: 'true', allow_multiple: 'true', file_ids: files.join(',') } : {}),
    })}`);
    const { code, picked } = await answer;
    if (files.some((id) => !picked.includes(id))) throw new UserError(`Choose all ${files.length} files on the page of Google, then press the button there.`);
    const tokens = await this.token({ grant_type: 'authorization_code', code, code_verifier: verifier, redirect_uri: address });
    if (!tokens.refresh_token) throw new UserError('Google did not let the launcher stay signed in. Try again.');
    this.access = { token: tokens.access_token, until: Date.now() + (tokens.expires_in - 60) * 1000 };
    this.store.data.google = { token: this.protect(tokens.refresh_token), account: null };
    const { user } = await (await this.call(`${sources.drive}/about?fields=user(displayName,emailAddress)`)).json();
    this.store.data.google.account = user.emailAddress || user.displayName;
    this.store.save();
    return this.account;
  }

  /** Google sends the browser back to this computer, to a port that is only open meanwhile. */
  async listen(state) {
    const server = http.createServer();
    await new Promise((resolve, reject) => { server.once('error', reject).listen(0, '127.0.0.1', resolve); });
    const answer = new Promise((resolve, reject) => {
      const timer = setTimeout(() => reject(new UserError('Nobody signed in. Try again when you have a minute.')), WAIT_MS);
      this.waiting = { stop: () => reject(new UserError('Cancelled.')) };
      server.on('request', (asked, reply) => {
        const values = new URL(asked.url, 'http://127.0.0.1').searchParams;
        if (values.get('state') !== state) {
          reply.writeHead(404).end();
          return;
        }
        reply.writeHead(200, { 'content-type': 'text/html', connection: 'close' }).end(DONE);
        if (values.get('code')) resolve({ code: values.get('code'), picked: (values.get('picked_file_ids') || '').split(',') });
        else reject(new UserError('You did not allow the launcher to use Google Drive.'));
      });
      server.once('close', () => clearTimeout(timer));
    });
    answer.catch(() => {}).finally(() => {
      this.waiting = null;
      server.close();
    });
    return { address: `http://127.0.0.1:${server.address().port}`, answer };
  }

  cancel() {
    this.waiting?.stop();
  }

  async token(values) {
    const response = await request(sources.googleToken, {
      method: 'POST', signal: AbortSignal.timeout(30_000),
      body: new URLSearchParams({ client_id: this.client.id, ...(this.client.secret ? { client_secret: this.client.secret } : {}), ...values }),
    });
    const answer = await response.json().catch(() => ({}));
    if (response.ok) return answer;
    if (answer.error === 'invalid_grant') {
      this.forget();
      throw new UserError('You are no longer signed in to Google. Sign in again on the Share and move page.');
    }
    throw new UserError(`Google did not accept the sign-in (${answer.error || response.status}).`);
  }

  async header() {
    const saved = this.store.data.google?.token;
    if (!saved) throw new UserError('Sign in with Google first, on the Share and move page.');
    if (!this.access || this.access.until < Date.now()) {
      const { access_token: token, expires_in: seconds } = await this.token({ grant_type: 'refresh_token', refresh_token: this.reveal(saved) });
      this.access = { token, until: Date.now() + (seconds - 60) * 1000 };
    }
    return { Authorization: `Bearer ${this.access.token}` };
  }

  /** One request to Google Drive. Throws in words for the user, unless `raw` asks for the answer whatever it is. */
  async call(url, { json, headers, raw = false, ...options } = {}) {
    const response = await request(url, {
      signal: AbortSignal.timeout(60_000), ...options, ...(json ? { body: JSON.stringify(json) } : {}),
      headers: { ...await this.header(), ...(json ? { 'Content-Type': 'application/json' } : {}), ...headers },
    });
    if (response.ok || raw) return response;
    const reason = (await response.json().catch(() => ({}))).error?.errors?.[0]?.reason;
    if (reason === 'storageQuotaExceeded') throw new UserError('The Google Drive of whoever shared this server is full.');
    if (response.status === 404) throw new UserError('Google Drive does not show the shared files to this account. Ask for access, or join again and choose all of the files.');
    throw Object.assign(new UserError(`Google Drive answered with an error (${reason || response.status}). Try again in a few minutes.`), { status: response.status });
  }

  /** Forgets the account on this computer. */
  forget() {
    delete this.store.data.google;
    this.access = null;
    this.store.save();
  }

  async signOut() {
    const saved = this.store.data.google?.token;
    this.forget();
    if (saved) await request(sources.googleRevoke, { method: 'POST', body: new URLSearchParams({ token: this.reveal(saved) }), signal: AbortSignal.timeout(10_000) }).catch(() => {});
  }
}

module.exports = { Google, SCOPE };
