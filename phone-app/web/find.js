'use strict';

/*
 * The way to a launcher from anywhere. Every message is locked with the key of this phone, see core/phone.js in the
 * launcher. The launcher's address changes; the newest one is on ntfy.sh, locked, under a name that only paired phones
 * know, see core/remote.js.
 */
const lock = (() => {
  const { secretbox, randomBytes, hash } = window.nacl;
  const toText = (bytes) => btoa(Array.from(bytes, (byte) => String.fromCharCode(byte)).join(''));
  const toBytes = (text) => Uint8Array.from(atob(text), (letter) => letter.charCodeAt(0));
  const toUrl = (bytes) => toText(bytes).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
  const fromUrl = (text) => toBytes(text.replace(/-/g, '+').replace(/_/g, '/'));

  function seal(value, key) {
    const nonce = randomBytes(secretbox.nonceLength);
    const box = secretbox(new TextEncoder().encode(JSON.stringify(value)), nonce, key);
    const all = new Uint8Array(nonce.length + box.length);
    all.set(nonce);
    all.set(box, nonce.length);
    return toText(all);
  }

  /** Null when it was not locked with this key. */
  function open(text, key) {
    try {
      const all = toBytes(text);
      const plain = secretbox.open(all.subarray(secretbox.nonceLength), all.subarray(0, secretbox.nonceLength), key);
      return plain && JSON.parse(new TextDecoder().decode(plain));
    } catch {
      return null;
    }
  }

  return { seal, open, toBase: toText, toUrl, fromUrl, newKey: () => randomBytes(secretbox.keyLength), topic: (key) => `cubora-${toUrl(hash(key)).slice(0, 40)}` };
})();

/** "gone": not paired any more. "away": the launcher does not answer. */
const trouble = (kind, text) => Object.assign(new Error(text), { kind });

/** One launcher: { id, key, beacon } as texts, as they are kept. Before pairing there is only a beacon. */
class Computer {
  constructor({ id, key, beacon }) {
    this.id = id;
    this.key = key && lock.fromUrl(key);
    this.beacon = lock.fromUrl(beacon);
    this.url = null;
    this.asked = 0;
    this.last = 0;
    this.ahead = 0; // how far the clock of the computer is ahead of ours
  }

  /** Looks up where the launcher is now. ntfy.sh allows one question every five seconds in the long run. */
  async find() {
    if (Date.now() - this.asked < 8000) return this.url;
    this.asked = Date.now();
    let text;
    try {
      const response = await fetch(`https://ntfy.sh/${lock.topic(this.beacon)}/json?poll=1&since=all`, { cache: 'no-store', signal: AbortSignal.timeout(15_000) });
      if (!response.ok) return this.url;
      text = await response.text();
    } catch {
      return this.url;
    }
    let newest = null;
    for (const line of text.split('\n')) {
      let message = null;
      try { message = JSON.parse(line).message; } catch { /* not a message */ }
      const said = message && lock.open(message, this.beacon);
      if (said && /^https:\/\/[a-z0-9-]+\.trycloudflare\.com$/.test(said.url) && !(newest?.at >= said.at)) newest = said;
    }
    if (newest) this.url = newest.url;
    return this.url;
  }

  async post(path, body) {
    const text = JSON.stringify(body);
    const once = async (url) => {
      if (!url) return null;
      try {
        const response = await fetch(url + path, { method: 'POST', body: text, signal: AbortSignal.timeout(40_000) });
        return { url, status: response.status, text: await response.text() };
      } catch {
        return null; // also when Cloudflare answers that nothing is there
      }
    };
    const before = this.url;
    let answer = await once(before);
    // Behind an old address there may be somebody else by now, so a "no" counts only from the newest one.
    if (answer?.status !== 200) {
      const now = await this.find();
      if (now !== before) answer = await once(now);
    }
    if (answer?.status === 200) return answer.text;
    if (answer?.status === 403) throw trouble('gone', 'This phone is not paired with the launcher any more.');
    throw trouble('away', 'The launcher does not answer.');
  }

  /** With the secret of an invitation. Resolves with what is to be kept. */
  async pair(secret, name) {
    const key = lock.newKey();
    const body = { box: lock.seal({ key: lock.toBase(key), name }, lock.fromUrl(secret)) };
    let text = null;
    for (let tries = 1; text === null; tries++) {
      try {
        text = await this.post('/pair', body);
      } catch (error) {
        if (error.kind === 'gone') throw new Error('This invitation does not work any more. Ask for a new one.');
        if (tries >= 6) throw new Error('The launcher does not answer. It has to be open on the computer, with From anywhere switched on.');
        await new Promise((resolve) => { setTimeout(resolve, 5000); }); // a new address takes a moment to be known everywhere
      }
    }
    const answer = lock.open(text, key);
    if (!answer?.id) throw new Error('Connecting did not work. Ask for a new invitation.');
    return { id: answer.id, key: lock.toUrl(key), beacon: lock.toUrl(this.beacon), name: String(answer.computer || 'Computer').slice(0, 60) };
  }

  async send(action, server, args, again = false) {
    const number = Math.max(this.last + 1, (Date.now() + this.ahead) * 1000 + Math.floor(Math.random() * 1000));
    this.last = number;
    const answer = lock.open(await this.post('/do', { id: this.id, box: lock.seal({ number, action, server, args }, this.key) }), this.key);
    if (!answer || answer.number !== number) throw trouble('away', 'The launcher does not answer.');
    if (answer.now) { // our clock is off
      if (again) throw trouble('away', 'The clock of this phone is wrong. Set it to automatic and try again.');
      this.ahead = answer.now - Date.now();
      this.last = 0;
      return this.send(action, server, args, true);
    }
    if (!answer.ok) throw new Error(answer.error);
    return answer;
  }
}
