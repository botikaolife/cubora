'use strict';

/**
 * Phone control: a small web page in the home network that does what the launcher can do. Off until wanted.
 *
 * Who may use it: only a phone that was paired. The launcher shows a QR code with an address and a secret behind the #,
 * which a browser never sends. The phone makes a key of its own and sends it locked with that secret, which works once
 * and for a few minutes. From then on every message, both ways, is locked with the phone's key (NaCl secretbox), with a
 * number in it that is never taken twice. So somebody else on the Wi-Fi can't read, change or repeat anything. The page
 * itself comes over plain HTTP, because no browser trusts a certificate for a home address; who could change traffic
 * inside the network could change the page. That is why it is for the home network and is not sent through playit.gg.
 */

const crypto = require('node:crypto');
const { EventEmitter } = require('node:events');
const fs = require('node:fs');
const http = require('node:http');
const net = require('node:net');
const os = require('node:os');
const path = require('node:path');
const nacl = require('tweetnacl');
const qrcode = require('qrcode-generator');
const deck = require('./deck');
const { lanAddresses } = require('./game-server');
const { UserError } = require('./net');

const PORT = 24680;
const PORTS_TRIED = 20;
const PAIR_MS = 5 * 60_000;
const CLOCK_MS = 60_000; // how far the clock of a phone may be off before it is told the time
const PATIENCE_MS = 20_000; // browsers give up on an answer after a minute
const MAX_BODY = 128 * 1024;
const MAX_PHONES = 20;
const KEPT_NOTICES = 30;
const LOG_LINES = 300;

const src = path.join(__dirname, '..', '..');
const TYPES = { '.html': 'text/html; charset=utf-8', '.js': 'text/javascript; charset=utf-8', '.css': 'text/css; charset=utf-8', '.svg': 'image/svg+xml', '.png': 'image/png' };
const HEADERS = {
  'Content-Security-Policy': "default-src 'none'; script-src 'self'; style-src 'self'; img-src 'self' data:; connect-src 'self'; frame-ancestors 'none'; base-uri 'none'; form-action 'none'",
  'X-Content-Type-Options': 'nosniff', 'Referrer-Policy': 'no-referrer', 'Cache-Control': 'no-store',
};

/** Every file the phone may have, by its address. The pages are the launcher's own. */
function files() {
  const found = { '/': path.join(src, 'phone', 'index.html'), '/nacl.js': require.resolve('tweetnacl/nacl-fast.min.js') };
  for (const file of fs.readdirSync(path.join(src, 'phone'))) found[`/phone/${file}`] = path.join(src, 'phone', file);
  for (const file of ['words.js', 'ui.js', 'style.css', 'logo.svg', 'icon.png']) found[`/${file}`] = path.join(src, 'renderer', file);
  for (const folder of ['pages', 'themes']) for (const file of fs.readdirSync(path.join(src, 'renderer', folder))) found[`/${folder}/${file}`] = path.join(src, 'renderer', folder, file);
  return found;
}

/**
 * What a phone may do with a server. Left out: what opens a window or a folder on the computer, what takes a file of the
 * computer, everything about the bot's token, and giving the server to other people.
 */
const ALLOWED = new Set([
  'start', 'stop', 'restart', 'kill', 'command', 'player', 'head', 'stats', 'worldLoad',
  'saveSettings', 'setFeature', 'readSettings', 'passwordCode', 'setPasswordLogin',
  'world', 'readWorld', 'setRule', 'readWorlds', 'createWorld', 'dropWaitingWorld', 'setInWorld', 'worldTask', 'renewWorld', 'plainWorld', 'villageLobby', 'startOver',
  'readDiscordSettings', 'setOnDiscord', 'readKit', 'changeKit',
  'backup', 'restoreBackup', 'deleteBackup', 'checkUpdates', 'updatePaper', 'updatePlugin',
  'plugins', 'removePlugin', 'togglePlugin', 'searchPlugins', 'installPlugin',
  'setResourcePack', 'requireResourcePack', 'removeResourcePack',
]);
const OWN = {
  pressButton: (server, id) => server.pressButton(String(id)),
  saveDeck: (server, buttons) => server.saveDeck(buttons),
  toPlayer: (server, action, name, other) => server.toPlayer(String(action), String(name), String(other ?? '')),
  manhunt: (server, on) => server.manhunt(on === true),
};

/** Addresses of a home network and of this computer itself. */
function isNear(address) {
  const ip = String(address || '').replace(/^::ffff:/i, '');
  if (net.isIPv4(ip)) return /^(10\.|127\.|192\.168\.|169\.254\.|172\.(1[6-9]|2\d|3[01])\.)/.test(ip);
  return ip === '::1' || /^f[cd][0-9a-f]{2}:|^fe[89ab][0-9a-f]:/i.test(ip);
}

const url64 = (bytes) => Buffer.from(bytes).toString('base64url');

/** Locks a message, with a fresh nonce in front. The other side does the same in phone/link.js. */
function seal(value, key) {
  const nonce = nacl.randomBytes(nacl.secretbox.nonceLength);
  return Buffer.concat([nonce, nacl.secretbox(Buffer.from(JSON.stringify(value)), nonce, key)]).toString('base64');
}

/** Null when it was not locked with this key, or was changed on the way. */
function open(text, key) {
  try {
    const bytes = new Uint8Array(Buffer.from(String(text), 'base64'));
    const cut = nacl.secretbox.nonceLength;
    const plain = nacl.secretbox.open(bytes.subarray(cut), bytes.subarray(0, cut), key);
    return plain && JSON.parse(Buffer.from(plain).toString());
  } catch {
    return null;
  }
}

/** The numbers are the time, in thousandths of a millisecond. Remembers which were used, so that a recorded message does nothing when it is sent again. */
class Numbers {
  constructor() {
    this.floor = (Date.now() - CLOCK_MS) * 1000; // nothing from before the launcher was opened
    this.used = new Set();
  }

  take(number) {
    // Not from the future either: that number would still be good after the launcher was opened again.
    if (!Number.isSafeInteger(number) || number <= this.floor || number > (Date.now() + CLOCK_MS) * 1000 || this.used.has(number)) return false;
    this.used.add(number);
    if (this.used.size > 1000) {
      const sorted = [...this.used].sort((a, b) => a - b);
      this.floor = sorted[499];
      this.used = new Set(sorted.slice(500));
    }
    return true;
  }
}

class PhoneControl extends EventEmitter {
  /**
   * @param {{ launcher: object, actions: Record<string, Function>, links: Record<string, string>,
   *   protect: (text: string) => string, reveal: (text: string) => string, addresses?: () => string[] }} options
   */
  constructor({ launcher, actions, links = {}, protect, reveal, addresses = lanAddresses }) {
    super();
    Object.assign(this, { launcher, links, protect, reveal, addresses });
    this.actions = { ...Object.fromEntries(Object.entries(actions).filter(([name]) => ALLOWED.has(name))), ...OWN };
    this.server = null;
    this.port = null;
    this.problem = null;
    this.pairing = null; // { secret, until }
    this.keys = new Map(); // id of the phone: { key, numbers }
    this.notices = [];
    this.noticed = 0;
    this.progress = null;
    launcher.on('notice', ({ kind, text }) => this.note(kind, text));
    launcher.on('progress', (progress) => { this.progress = progress; });
  }

  /** A message for the phones. */
  note(kind, text) {
    this.notices.push({ kind, text, number: ++this.noticed });
    this.notices.splice(0, Math.max(0, this.notices.length - KEPT_NOTICES));
  }

  get settings() {
    return { on: false, port: PORT, phones: [], ...this.launcher.store.data.phone };
  }

  save(values) {
    this.launcher.store.data.phone = { ...this.settings, ...values };
    this.launcher.store.save();
  }

  /** The address of this computer that phones use. With several networks the user can say which. */
  host() {
    const all = this.addresses();
    return all.includes(this.settings.host) ? this.settings.host : all[0] || null;
  }

  useAddress(address) {
    if (!this.addresses().includes(address)) throw new UserError('This computer does not have this address any more.');
    this.save({ host: address });
    return this.info();
  }

  /** What the launcher's page shows. The QR code is only there while a phone can be paired with it. */
  info() {
    const { on, phones } = this.settings;
    const address = this.host();
    if (this.pairing && Date.now() > this.pairing.until) this.pairing = null;
    const url = on && this.server && address ? `http://${address}:${this.port}/` : null;
    return {
      on, url, address, addresses: this.addresses(), problem: this.problem,
      phones: phones.map(({ id, name, added, seen }) => ({ id, name, added, seen })),
      pairing: this.pairing && url ? { until: this.pairing.until, code: picture(`${url}#pair=${url64(this.pairing.secret)}`) } : null,
    };
  }

  changed() {
    this.emit('changed', this.info());
  }

  async set(on) {
    this.save({ on: on === true });
    if (on === true) await this.start();
    else await this.stop();
    this.changed();
    return this.info();
  }

  /** At the start of the launcher, and when it is switched on. */
  async start() {
    if (!this.settings.on || this.server) return;
    this.problem = null;
    this.files = files();
    const wanted = this.settings.port;
    for (let port = wanted; port < wanted + PORTS_TRIED; port++) {
      try {
        await this.listen(port);
        // The same address next time, or what was saved on the phone's home screen stops working.
        if (port !== wanted) this.save({ port });
        return;
      } catch (error) {
        if (!['EADDRINUSE', 'EACCES'].includes(error.code)) {
          this.problem = `Phone control could not start: ${error.message}`;
          return;
        }
      }
    }
    this.problem = 'Phone control could not start: no free port was found.';
  }

  listen(port) {
    const server = http.createServer((request, response) => {
      this.answer(request, response).catch((error) => {
        console.error(error);
        if (!response.headersSent) response.writeHead(500, HEADERS);
        response.end();
      });
    });
    server.on('connection', (socket) => { if (!isNear(socket.remoteAddress)) socket.destroy(); });
    server.maxConnections = 100;
    server.requestTimeout = 30_000;
    server.headersTimeout = 10_000;
    return new Promise((resolve, reject) => {
      server.once('error', reject);
      server.listen(port, '0.0.0.0', () => {
        server.off('error', reject);
        server.on('error', (error) => console.error(error));
        this.server = server;
        this.port = server.address().port;
        resolve();
      });
    });
  }

  async stop() {
    this.pairing = null;
    const { server } = this;
    this.server = null;
    if (!server) return;
    server.closeAllConnections();
    await new Promise((resolve) => { server.close(resolve); });
  }

  /** Shows a new code. The one before stops working. */
  pair() {
    if (!this.server) throw new UserError('Switch phone control on first.');
    if (!this.addresses().length) throw new UserError('This computer is not on a network. Connect it to your Wi-Fi or router first.');
    if (this.settings.phones.length >= MAX_PHONES) throw new UserError('Remove a phone first. There can be up to 20.');
    this.pairing = { secret: nacl.randomBytes(nacl.secretbox.keyLength), until: Date.now() + PAIR_MS };
    return this.info();
  }

  stopPairing() {
    this.pairing = null;
    return this.info();
  }

  remove(id) {
    this.save({ phones: this.settings.phones.filter((one) => one.id !== id) });
    this.keys.delete(id);
    this.changed();
    return this.info();
  }

  // ---- answering -----------------------------------------------------------------------------------

  async answer(request, response) {
    const { pathname } = new URL(request.url, 'http://phone');
    if (request.method === 'GET') {
      const file = Object.hasOwn(this.files, pathname) ? this.files[pathname] : null;
      const type = file && TYPES[path.extname(file)];
      response.writeHead(type ? 200 : 404, { ...HEADERS, ...(type && { 'Content-Type': type }) });
      response.end(type ? await fs.promises.readFile(file) : '');
      return;
    }
    const body = request.method === 'POST' && ['/pair', '/do'].includes(pathname) ? await read(request) : null;
    const answer = !body ? null : pathname === '/pair' ? this.accept(body) : await this.handle(body);
    // Says nothing about why: a stranger learns nothing, and a paired phone asks to be paired again.
    response.writeHead(answer ? 200 : 403, { ...HEADERS, 'Content-Type': 'text/plain' });
    response.end(answer || '');
  }

  /** A phone that scanned the code brings its key. */
  accept(body) {
    const { pairing } = this;
    if (!pairing || Date.now() > pairing.until) return null;
    const asked = open(body.box, pairing.secret);
    const key = Buffer.from(String(asked?.key || ''), 'base64');
    if (key.length !== nacl.secretbox.keyLength) return null;
    this.pairing = null;
    const id = crypto.randomBytes(6).toString('hex');
    const name = String(asked.name || '').replace(/[^\p{L}\p{N} ._-]/gu, '').trim().slice(0, 40) || 'Phone';
    this.save({ phones: [...this.settings.phones, { id, name, key: this.protect(key.toString('base64')), added: Date.now(), seen: Date.now() }] });
    this.launcher.emit('notice', { kind: 'ok', text: `Paired: ${name}.` });
    this.changed();
    return seal({ id }, key);
  }

  keyOf(id) {
    if (this.keys.has(id)) return this.keys.get(id);
    const phone = this.settings.phones.find((one) => one.id === id);
    if (!phone) return null;
    try {
      const known = { key: new Uint8Array(Buffer.from(this.reveal(phone.key), 'base64')), numbers: new Numbers() };
      if (known.key.length !== nacl.secretbox.keyLength) return null;
      this.keys.set(id, known);
      return known;
    } catch {
      return null; // the key store of the computer changed; the phone is paired again
    }
  }

  async handle(body) {
    const known = typeof body.id === 'string' ? this.keyOf(body.id) : null;
    const asked = known && open(body.box, known.key);
    if (!asked) return null;
    const reply = (value) => seal({ number: asked.number, ...value }, known.key);
    if (!known.numbers.take(asked.number)) return reply({ now: Date.now() });
    this.seen(body.id);
    try {
      const work = this.run(asked);
      let timer;
      const late = await Promise.race([work.then(() => false, () => false), new Promise((resolve) => { timer = setTimeout(resolve, PATIENCE_MS, true); })]);
      clearTimeout(timer);
      if (!late) return reply({ ok: true, value: (await work) ?? null });
      // How it ends is told as a message.
      work.then((value) => this.note('ok', typeof value === 'string' ? value : 'Done.'), (error) => this.note('error', words(error)));
      return reply({ ok: true, late: true });
    } catch (error) {
      return reply({ ok: false, error: words(error) });
    }
  }

  /** Kept roughly, so that the file is not written every second. */
  seen(id) {
    const phone = this.settings.phones.find((one) => one.id === id);
    if (!phone || Date.now() - phone.seen < 10 * 60_000) return;
    this.save({ phones: this.settings.phones.map((one) => (one.id === id ? { ...one, seen: Date.now() } : one)) });
    this.changed();
  }

  async run({ action, server: id, args }) {
    const given = Array.isArray(args) ? args : [];
    if (action === 'look') return this.look(id, given[0]);
    if (action === 'words') return this.launcher.words();
    if (action === 'link') {
      if (!Object.hasOwn(this.links, given[0])) throw new UserError('Unknown page.');
      return this.links[given[0]];
    }
    const server = this.launcher.installed().find((one) => one.id === id);
    if (!server) throw new UserError('This server is not in the launcher any more.');
    if (action === 'lines') return server.server.lines.slice(-LOG_LINES);
    if (!Object.hasOwn(this.actions, action)) throw new UserError('This only works on the computer.');
    return this.actions[action](server, ...given);
  }

  /** Everything the page draws, asked every moment. Sent only when it is not what the phone already has. */
  look(id, { tag, notice } = {}) {
    const all = this.launcher.installed();
    const server = all.find((one) => one.id === id) || (all.length === 1 ? all[0] : this.launcher.opened && id === undefined ? this.launcher.opened : null);
    const state = {
      ...this.launcher.snapshot(server), canUpdate: false, google: null, computer: os.hostname(),
      deck: server?.deck() || [], deckSteps: deck.STEPS.map((one) => ({ ...one, options: one.options && Object.entries(one.options) })), deckColours: deck.COLOURS, deckMax: deck.MAX_STEPS,
    };
    const now = crypto.createHash('sha1').update(JSON.stringify(state)).digest('base64');
    return {
      tag: now, ...(now !== tag && { state }), progress: server?.busy ? this.progress : null,
      notice: this.noticed, notices: Number.isInteger(notice) ? this.notices.filter((one) => one.number > notice) : [],
    };
  }
}

function words(error) {
  if (error instanceof UserError) return error.message;
  console.error(error);
  return `Something went wrong: ${error.message}`;
}

/** The small JSON of a request, or null when it is none. */
async function read(request) {
  const parts = [];
  let size = 0;
  for await (const part of request) {
    size += part.length;
    if (size > MAX_BODY) return null;
    parts.push(part);
  }
  try {
    const value = JSON.parse(Buffer.concat(parts).toString());
    return value && typeof value === 'object' ? value : null;
  } catch {
    return null;
  }
}

/** A QR code as a picture for an <img>. */
function picture(text) {
  const code = qrcode(0, 'M');
  code.addData(text);
  code.make();
  return `data:image/svg+xml;base64,${Buffer.from(code.createSvgTag({ cellSize: 4, margin: 16, scalable: true })).toString('base64')}`;
}

module.exports = { ALLOWED, PhoneControl, isNear, open, seal };
