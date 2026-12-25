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
const RETRY_MS = [1000, 4000];
const WAIT_MS = 10 * 60_000;
const DONE = '<!DOCTYPE html><meta charset="utf-8"><title>Cubora Launcher</title><body style="font:18px system-ui;padding:15vh 20px;text-align:center">You can close this page and go back to the Cubora Launcher.';

class Google {
  /**
   * @param {{ client: { id?: string, secret?: string }, store: object, protect: (text: string) => string,
   *   reveal: (text: string) => string, openPage: (url: string) => void, changed?: () => void }} options client: how Google knows this app
   */
  constructor({ client, store, protect, reveal, openPage, changed = () => {} }) {
    Object.assign(this, { client: client || {}, store, protect, reveal, openPage, changed });
    this.access = null; // { token, until }
    this.waiting = null;
  }

  /** Google sign-in needs an app registration, which a build of the launcher can be without. */
  get offered() {
    return Boolean(this.client.id);
  }

  /** What friends see as the name of the user, unless they typed another. */
  get name() {
    return this.store.data.google?.name || null;
  }

  get account() {
    return this.store.data.google?.account || null;
  }

  /**
   * Opens the sign-in page. With `pick`, the user also picks a file there, which is how a shared file becomes readable;
   * resolves with its id. `pick` is what Google shows to choose from: { mimetypes } or { file_ids }. `stay`: only the
   * account that is signed in already will do.
   */
  async signIn({ pick = null, stay = false } = {}) {
    if (!this.offered) throw new UserError('This launcher was built without Google sign-in. Use a shared folder instead.');
    this.cancel();
    const verifier = crypto.randomBytes(48).toString('base64url');
    const state = crypto.randomBytes(16).toString('base64url');
    const { address, answer } = await this.listen(state);
    this.openPage(`${sources.googleSignIn}?${new URLSearchParams({
      client_id: this.client.id, redirect_uri: address, response_type: 'code', scope: SCOPE, access_type: 'offline', prompt: 'consent', state,
      code_challenge: crypto.createHash('sha256').update(verifier).digest('base64url'), code_challenge_method: 'S256',
      ...(pick ? { trigger_onepick: 'true', ...pick } : {}), ...(this.account ? { login_hint: this.account } : {}),
    })}`);
    const { code, picked } = await answer;
    if (pick && !picked) throw new UserError('No server was chosen on the page of Google. Ask your friend to invite the email address you signed in with.');
    const tokens = await this.token({ grant_type: 'authorization_code', code, code_verifier: verifier, redirect_uri: address });
    if (!tokens.refresh_token) throw new UserError('Google did not let the launcher stay signed in. Try again.');
    this.access = { token: tokens.access_token, until: Date.now() + (tokens.expires_in - 60) * 1000 };
    const before = this.store.data.google;
    this.store.data.google = { token: this.protect(tokens.refresh_token), account: null };
    try {
      const { user } = await (await this.call(`${sources.drive}/about?fields=user(displayName,emailAddress)`)).json();
      const account = user.emailAddress || user.displayName;
      if (stay && before?.account && before.account !== account) throw new UserError(`Your other shared servers use ${before.account}. Choose that account on the page of Google too.`);
      Object.assign(this.store.data.google, { account, name: user.displayName || account.split('@')[0] });
    } catch (error) {
      this.store.data.google = before;
      this.access = null;
      throw error;
    }
    this.store.save();
    return picked;
  }

  /** Google sends the browser back to this computer, to a port that is only open meanwhile. */
  async listen(state) {
    const server = http.createServer();
    await new Promise((resolve, reject) => { server.once('error', reject).listen(0, '127.0.0.1', resolve); });
    const answer = new Promise((resolve, reject) => {
      const timer = setTimeout(() => reject(new UserError('Nobody signed in. Try again when you have a minute.')), WAIT_MS);
      this.waiting = { stop: () => reject(new UserError('Cancelled.')) };
      this.changed();
      server.on('request', (asked, reply) => {
        const values = new URL(asked.url, 'http://127.0.0.1').searchParams;
        if (values.get('state') !== state) {
          reply.writeHead(404).end();
          return;
        }
        reply.writeHead(200, { 'content-type': 'text/html', connection: 'close' }).end(DONE);
        if (values.get('code')) resolve({ code: values.get('code'), picked: (values.get('picked_file_ids') || '').split(',')[0] || null });
        else reject(new UserError('You did not allow the launcher to use Google Drive.'));
      });
      server.once('close', () => clearTimeout(timer));
    });
    answer.catch(() => {}).finally(() => {
      this.waiting = null;
      server.close();
      this.changed();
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
      throw new UserError('You are no longer signed in to Google. Sign in again on the Share page.');
    }
    throw new UserError(`Google did not accept the sign-in (${answer.error || response.status}).`);
  }

  async header() {
    const saved = this.store.data.google?.token;
    if (!saved) throw new UserError('Sign in with Google first, on the Share page.');
    if (!this.access || this.access.until < Date.now()) {
      const { access_token: token, expires_in: seconds } = await this.token({ grant_type: 'refresh_token', refresh_token: this.reveal(saved) });
      this.access = { token, until: Date.now() + (seconds - 60) * 1000 };
    }
    return { Authorization: `Bearer ${this.access.token}` };
  }

  /** One request to Google Drive. Throws in words for the user, unless `raw` asks for the answer whatever it is. */
  async call(url, { json, headers, raw = false, ...options } = {}) {
    const ask = async () => request(url, {
      signal: AbortSignal.timeout(60_000), ...options, ...(json ? { body: JSON.stringify(json) } : {}),
      headers: { ...await this.header(), ...(json ? { 'Content-Type': 'application/json' } : {}), ...headers },
    });
    let response = await ask();
    if (response.status === 401) {
      this.access = null; // it ran out early; the sign-in itself still counts
      response = await ask();
    }
    if (response.ok || raw) return response;
    // Google is busy for a moment. What makes something new is not repeated, or it could be there twice.
    for (const wait of options.method === 'POST' ? [] : RETRY_MS) {
      if (response.status < 500 && response.status !== 429) break;
      await new Promise((resolve) => { setTimeout(resolve, wait); });
      response = await ask();
      if (response.ok) return response;
    }
    const reason = (await response.json().catch(() => ({}))).error?.errors?.[0]?.reason;
    if (reason === 'storageQuotaExceeded') throw new UserError('The Google Drive of whoever shared this server is full.');
    if (response.status === 404) throw new UserError('Google Drive does not show this shared server to your account. Ask your friend to invite you again, then join it again.');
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
