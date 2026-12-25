'use strict';

/*
 * The way to the launcher in the home network. From elsewhere, phone-app/ does the same. Every message is locked with the key of this phone, see main/core/phone.js. It gives the
 * pages the same window.cubora.call() as in the launcher.
 */
(() => {
  const PAIRED = 'cubora-phone';
  const { secretbox, randomBytes } = window.nacl;
  const encoder = new TextEncoder();
  const decoder = new TextDecoder();

  const toText = (bytes) => btoa(Array.from(bytes, (byte) => String.fromCharCode(byte)).join(''));
  const toBytes = (text) => Uint8Array.from(atob(text), (letter) => letter.charCodeAt(0));
  const fromUrl = (text) => toBytes(text.replace(/-/g, '+').replace(/_/g, '/'));

  function seal(value, key) {
    const nonce = randomBytes(secretbox.nonceLength);
    const box = secretbox(encoder.encode(JSON.stringify(value)), nonce, key);
    const all = new Uint8Array(nonce.length + box.length);
    all.set(nonce);
    all.set(box, nonce.length);
    return toText(all);
  }

  function open(text, key) {
    const all = toBytes(text);
    const plain = secretbox.open(all.subarray(secretbox.nonceLength), all.subarray(0, secretbox.nonceLength), key);
    return plain && JSON.parse(decoder.decode(plain));
  }

  /* iPhones keep the storage of a page on the home screen apart from Safari's, so there the key travels in the address. */
  const apple = /iPhone|iPad|iPod/.test(navigator.userAgent) || (/Macintosh/.test(navigator.userAgent) && navigator.maxTouchPoints > 1);

  let phone = null; // { id, key }
  let last = 0;
  let ahead = 0; // how far the clock of the computer is ahead of ours

  function keep(id, key) {
    phone = { id, key };
    const both = `${id}.${toText(key)}`;
    try { localStorage.setItem(PAIRED, both); } catch { /* private window: works until it is closed */ }
    history.replaceState(null, '', apple ? `/#phone=${encodeURIComponent(both)}` : '/');
  }

  function remember() {
    const inAddress = /^#phone=(.+)$/.exec(location.hash);
    let both = inAddress && decodeURIComponent(inAddress[1]);
    try { both ||= localStorage.getItem(PAIRED); } catch { /* as above */ }
    const [id, key] = (both || '').split('.');
    try {
      if (id && toBytes(key).length === secretbox.keyLength) keep(id, toBytes(key));
    } catch { /* not a key */ }
  }

  function forget() {
    phone = null;
    try { localStorage.removeItem(PAIRED); } catch { /* as above */ }
    history.replaceState(null, '', '/');
  }

  /** Something the page can act on: "gone" (not paired any more) or "away" (the launcher does not answer). */
  function trouble(kind, text) {
    return Object.assign(new Error(text), { kind });
  }

  async function post(path, body) {
    let response;
    try {
      response = await fetch(path, { method: 'POST', body: JSON.stringify(body) });
    } catch {
      throw trouble('away', 'The launcher does not answer.');
    }
    if (response.status === 403) throw trouble('gone', 'This phone is not paired with the launcher any more.');
    if (!response.ok) throw trouble('away', 'The launcher does not answer.');
    return response.text();
  }

  const model = () => (/iPhone/.test(navigator.userAgent) ? 'iPhone' : apple ? 'iPad'
    : /Android [\d.]+; (?!K\))([^;)]{2,30})/.exec(navigator.userAgent)?.[1] || (/Android/.test(navigator.userAgent) ? 'Android phone' : 'Browser'));

  /** With the secret from the QR code. */
  async function pair(secret) {
    const key = randomBytes(secretbox.keyLength);
    history.replaceState(null, '', '/'); // it works only once
    const answer = open(await post('/pair', { box: seal({ key: toText(key), name: model() }, fromUrl(secret)) }), key);
    if (!answer?.id) throw trouble('gone', 'Pairing did not work.');
    keep(answer.id, key);
  }

  async function send(action, server, args, again = false) {
    if (!phone) throw trouble('gone', 'This phone is not paired with the launcher any more.');
    const { id, key } = phone;
    const number = Math.max(last + 1, (Date.now() + ahead) * 1000 + Math.floor(Math.random() * 1000));
    last = number;
    const answer = open(await post('/do', { id, box: seal({ number, action, server, args }, key) }), key);
    if (!answer || answer.number !== number) throw trouble('away', 'The launcher does not answer.');
    if (answer.now) { // our clock is off
      if (again) throw trouble('away', 'The clock of this phone is wrong. Set it to automatic and try again.');
      ahead = answer.now - Date.now();
      last = 0;
      return send(action, server, args, true);
    }
    if (!answer.ok) throw new Error(answer.error);
    return answer;
  }

  /** Whether this phone should not vibrate; given a value, remembers it. */
  function quiet(value) {
    try {
      if (value !== undefined) localStorage.setItem('quiet', value ? 'yes' : 'no');
      return localStorage.getItem('quiet') === 'yes';
    } catch {
      return Boolean(value);
    }
  }

  window.phoneLink = { pair, send, forget, remember, quiet, paired: () => Boolean(phone) };
})();
