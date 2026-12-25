'use strict';

/**
 * Phone control: a small web page that does what the launcher can do. Off until wanted.
 *
 * Who may use it: only a phone that was paired. The launcher shows a QR code with an address and a secret behind the #,
 * which a browser never sends. The phone makes a key of its own and sends it locked with that secret, which works once
 * and for a few minutes. From then on every message, both ways, is locked with the phone's key (NaCl secretbox), with a
 * number in it that is never taken twice. So nobody on the way can read, change or repeat anything.
 *
 * At home the page itself comes over plain HTTP, because no browser trusts a certificate for a home address; who could
 * change traffic inside the network could change the page. That listener refuses addresses outside a home network.
 *
 * From anywhere is a second switch, see remote.js. It has a listener of its own that only this computer can reach and
 * that hands out no files, only locked answers. The page then is the app in phone-app/ at the root of the repository,
 * which keeps the keys and gets the rest of the page from here, locked too.
 *
 * Invited people get a phone that sees one server only, with the role "all" (what the launcher can do with a server) or
 * "helper" (the everyday things, listed in HELPER). Everything is checked here, whatever the page shows.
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
const { Remote } = require('./remote');
const sources = require('./sources');

const PORT = 24680;
const PORTS_TRIED = 20;
const PAIR_MS = 5 * 60_000;
const INVITE_MS = 24 * 3_600_000;
const CLOCK_MS = 60_000; // how far the clock of a phone may be off before it is told the time
const PATIENCE_MS = 20_000; // browsers give up on an answer after a minute
const MAX_BODY = 128 * 1024;
const MAX_PHONES = 20;
const KEPT_NOTICES = 30;
const LOG_LINES = 300;
const MAX_INVITES = 10;
const SAMPLE_MS = 20_000; // for the graphs
const SAMPLES = 360; // two hours
const ROLES = ['all', 'helper'];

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
  'saveSettings', 'setFeature', 'setFeatures', 'setSurvivalType', 'readSettings', 'passwordCode', 'setPasswordLogin',
  'world', 'readWorld', 'setRule', 'readWorlds', 'createWorld', 'dropWaitingWorld', 'setInWorld', 'worldTask', 'renewWorld', 'plainWorld', 'villageLobby', 'startOver',
  'readDiscordSettings', 'setOnDiscord', 'readKit', 'changeKit',
  'backup', 'restoreBackup', 'deleteBackup', 'checkUpdates', 'updatePaper', 'updatePlugin',
  'plugins', 'removePlugin', 'togglePlugin', 'searchPlugins', 'installPlugin',
  'setResourcePack', 'requireResourcePack', 'removeResourcePack',
]);
const OWN = {
  // Without the last argument of the computer's own: a phone does not name folders of the computer.
  createWorld: (server, kind, name, twists, features) => server.createWorld(String(kind), String(name), (twists || []).map(String), (features || []).map(String)),
  pressButton: (server, id) => server.pressButton(String(id)),
  saveDeck: (server, buttons) => server.saveDeck(buttons),
  toPlayer: (server, action, name, other) => server.toPlayer(String(action), String(name), String(other ?? '')),
  manhunt: (server, on) => server.manhunt(on === true),
  sayToAll: (server, text) => server.say(deck.COMMANDS.say(deck.check([{ name: 'say', steps: [{ do: 'say', value: text }] }])[0].steps[0].value)),
  setDifficulty: (server, value) => server.saveSettings({ difficulty: String(value) }),
};

/** All that an invited helper may do: no typed commands, files, plugins, players' rights or settings. */
const HELPER = new Set([
  'start', 'stop', 'restart', 'kill', 'backup', 'stats', 'history', 'worldLoad', 'head',
  'world', 'readWorlds', 'setRule', 'setInWorld', 'setDifficulty', 'pressButton', 'sayToAll', 'toPlayer', 'manhunt', 'player',
]);
/* What of the state a helper gets to see. No addresses, folders, lists of people or settings. */
const HELPER_SEES = ['version', 'app', 'open', 'id', 'name', 'memoryMb', 'busy', 'server', 'paper', 'rules', 'worlds', 'computer', 'deckColours', 'deckIcons', 'deckMax'];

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
   * @param {{ launcher: object, actions: Record<string, Function>, links: Record<string, string>, folder: string,
   *   protect: (text: string) => string, reveal: (text: string) => string, addresses?: () => string[], remote?: object }} options
   */
  constructor({ launcher, actions, links = {}, folder, protect, reveal, addresses = lanAddresses, remote = {} }) {
    super();
    Object.assign(this, { launcher, links, folder, protect, reveal, addresses, remoteOptions: remote });
    this.actions = { ...Object.fromEntries(Object.entries(actions).filter(([name]) => ALLOWED.has(name))), ...OWN, history: (server) => this.past.get(server.id) || [] };
    this.server = null;
    this.port = null;
    this.problem = null;
    this.pairing = null; // { secret, until }
    this.keys = new Map(); // id of the phone: { key, numbers }
    this.notices = [];
    this.noticed = 0;
    this.progress = null;
    this.past = new Map(); // id of the server: what it measured
    this.remote = null; // the way in from outside
    launcher.on('notice', ({ kind, text, server }) => this.note(kind, text, { server }));
    launcher.on('progress', (progress) => { this.progress = progress; });
  }

  /** A message for the phones. Invited ones only get what is about their server or their own doing. */
  note(kind, text, { server = null, phone = null } = {}) {
    this.notices.push({ kind, text, server, phone, number: ++this.noticed });
    this.notices.splice(0, Math.max(0, this.notices.length - KEPT_NOTICES));
  }

  get settings() {
    return { on: false, port: PORT, phones: [], far: false, invites: [], ...this.launcher.store.data.phone };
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

  /** What the launcher's page shows. The codes are only there while a phone can be paired with them. */
  info() {
    const { on, phones, far } = this.settings;
    const address = this.host();
    if (this.pairing && Date.now() > this.pairing.until) this.pairing = null;
    const url = on && this.server && address ? `http://${address}:${this.port}/` : null;
    const outside = this.remote?.state === 'on';
    const link = (secret) => (outside ? this.farLink(secret) : url && `${url}#pair=${url64(secret)}`);
    const pairing = this.pairing && link(this.pairing.secret);
    const serverName = (id) => (id ? this.launcher.installed().find((one) => one.id === id)?.store.data.name ?? 'A server that is gone' : null);
    return {
      on, url, address, addresses: this.addresses(), problem: this.problem,
      far: { on: far, state: this.remote?.state || 'off', problem: this.remote?.problem || null, step: this.remote?.step || null },
      phones: phones.map(({ id, name, added, seen, role = 'all', server = null }) => ({ id, name, added, seen, role, only: serverName(server) })),
      pairing: pairing ? { until: this.pairing.until, outside, code: picture(pairing) } : null,
      invites: this.invites().map(({ id, until, role, server, secret }) => ({ id, until, role, only: serverName(server), link: this.farLink(secret), code: picture(this.farLink(secret)) })),
      servers: this.launcher.installed().map((one) => ({ id: one.id, name: one.store.data.name })),
    };
  }

  /** The secret and the key that finds this launcher. Both stay behind the #, so no website gets them. */
  farLink(secret) {
    return `${sources.phoneApp}#pair=${url64(secret)}.${url64(this.beacon())}`;
  }

  /** The key the address outside is locked with. The same for all phones; it only tells where the launcher is. */
  beacon() {
    if (this.beaconKey) return this.beaconKey;
    try {
      const saved = this.settings.beacon && new Uint8Array(Buffer.from(this.reveal(this.settings.beacon), 'base64'));
      if (saved?.length === nacl.secretbox.keyLength) return (this.beaconKey = saved);
    } catch { /* the key store of the computer changed; the phones are paired again anyway */ }
    this.beaconKey = nacl.randomBytes(nacl.secretbox.keyLength);
    this.save({ beacon: this.protect(Buffer.from(this.beaconKey).toString('base64')) });
    return this.beaconKey;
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

  /** The switch for "from anywhere". */
  async setFar(on) {
    if (on === true && !this.server) throw new UserError('Switch phone control on first.');
    this.save({ far: on === true });
    if (on === true) await this.openFar();
    else await this.closeFar();
    this.changed();
    return this.info();
  }

  async openFar() {
    if (this.remote) return;
    // Only the tunnel's program on this computer reaches this one.
    this.farServer = await listen((request, response) => this.answerFar(request, response), 0, '127.0.0.1');
    this.remote = new Remote({ folder: this.folder, key: this.beacon(), seal, ...this.remoteOptions });
    this.remote.on('changed', () => this.changed());
    this.remote.start(this.farServer.address().port);
  }

  async closeFar() {
    const { remote, farServer } = this;
    this.remote = null;
    this.farServer = null;
    remote?.removeAllListeners();
    remote?.stop();
    await close(farServer);
  }

  /** At the start of the launcher, and when it is switched on. */
  async start() {
    if (!this.settings.on || this.server) return;
    this.problem = null;
    this.files = files();
    const wanted = this.settings.port;
    for (let port = wanted; port < wanted + PORTS_TRIED && !this.server; port++) {
      try {
        this.server = await listen((request, response) => this.answer(request, response), port, '0.0.0.0');
        this.server.on('connection', (socket) => { if (!isNear(socket.remoteAddress)) socket.destroy(); });
        this.port = this.server.address().port;
        // The same address next time, or what was saved on the phone's home screen stops working.
        if (port !== wanted) this.save({ port });
      } catch (error) {
        if (!['EADDRINUSE', 'EACCES'].includes(error.code)) {
          this.problem = `Phone control could not start: ${error.message}`;
          return;
        }
      }
    }
    if (!this.server) {
      this.problem = 'Phone control could not start: no free port was found.';
      return;
    }
    this.sampler = setInterval(() => this.sample(), SAMPLE_MS);
    this.sampler.unref();
    if (this.settings.far) await this.openFar().catch((error) => console.error(error));
  }

  async stop() {
    this.pairing = null;
    clearInterval(this.sampler);
    await this.closeFar();
    const { server } = this;
    this.server = null;
    await close(server);
  }

  /** How each running server does, for the graphs. */
  async sample() {
    if (this.sampling || !this.settings.phones.length) return;
    this.sampling = true;
    try {
      for (const server of this.launcher.installed().filter((one) => one.server.state === 'running')) {
        const now = await server.stats().catch(() => null);
        if (!now) continue;
        const past = this.past.get(server.id) || [];
        past.push({ at: Date.now(), ...now, players: server.server.players.size });
        this.past.set(server.id, past.slice(-SAMPLES));
      }
    } finally {
      this.sampling = false;
    }
  }

  /** Shows a new code. The one before stops working. */
  pair() {
    if (!this.server) throw new UserError('Switch phone control on first.');
    if (this.remote?.state !== 'on' && !this.addresses().length) throw new UserError('This computer is not on a network. Connect it to your Wi-Fi or router first.');
    if (this.settings.phones.length >= MAX_PHONES) throw new UserError('Remove a phone first. There can be up to 20.');
    this.pairing = { secret: nacl.randomBytes(nacl.secretbox.keyLength), until: Date.now() + PAIR_MS };
    return this.info();
  }

  stopPairing() {
    this.pairing = null;
    return this.info();
  }

  /** Invitations that still work. They are kept when the launcher closes, as they are good for a day. */
  invites() {
    const good = this.settings.invites.filter((one) => one.until > Date.now());
    return good.flatMap((one) => {
      try {
        return [{ ...one, secret: new Uint8Array(Buffer.from(this.reveal(one.secret), 'base64')) }];
      } catch {
        return [];
      }
    });
  }

  /** A link for somebody else: one phone, one server, one day. */
  invite(server, role) {
    if (this.remote?.state !== 'on') throw new UserError('Switch on From anywhere first, and wait until it is ready.');
    if (!ROLES.includes(role)) throw new UserError('Choose what they may do.');
    if (!this.launcher.installed().some((one) => one.id === server)) throw new UserError('Choose a server.');
    if (this.settings.phones.length >= MAX_PHONES) throw new UserError('Remove a phone first. There can be up to 20.');
    const invites = this.settings.invites.filter((one) => one.until > Date.now());
    if (invites.length >= MAX_INVITES) throw new UserError('There are 10 open invitations. Take one back first.');
    const secret = Buffer.from(nacl.randomBytes(nacl.secretbox.keyLength)).toString('base64');
    this.save({ invites: [...invites, { id: crypto.randomBytes(6).toString('hex'), secret: this.protect(secret), until: Date.now() + INVITE_MS, role, server }] });
    return this.info();
  }

  dropInvite(id) {
    this.save({ invites: this.settings.invites.filter((one) => one.id !== id) });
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
    await this.message(request, response, pathname, HEADERS);
  }

  /** The way in from outside knows two addresses and hands out no file. Any page may ask; without a key it gets nothing. */
  async answerFar(request, response) {
    await this.message(request, response, request.url, { ...HEADERS, 'Access-Control-Allow-Origin': '*', 'X-Cubora': 'phone' });
  }

  async message(request, response, pathname, headers) {
    const body = request.method === 'POST' && ['/pair', '/do'].includes(pathname) ? await read(request) : null;
    const answer = !body ? null : pathname === '/pair' ? this.accept(body) : await this.handle(body);
    // Says nothing about why: a stranger learns nothing, and a paired phone asks to be paired again.
    response.writeHead(answer ? 200 : 403, { ...headers, 'Content-Type': 'text/plain' });
    response.end(answer || '');
  }

  /** A phone that has the code, or an invitation, brings its key. */
  accept(body) {
    if (this.settings.phones.length >= MAX_PHONES) return null;
    const mine = this.pairing && Date.now() <= this.pairing.until ? [this.pairing] : [];
    let asked = null;
    const used = [...mine, ...this.invites()].find((one) => { asked = open(body.box, one.secret); return asked; });
    const key = Buffer.from(String(asked?.key || ''), 'base64');
    if (key.length !== nacl.secretbox.keyLength) return null;
    if (used === this.pairing) this.pairing = null;
    else this.dropInvite(used.id);
    const id = crypto.randomBytes(6).toString('hex');
    const name = String(asked.name || '').replace(/[^\p{L}\p{N} ._-]/gu, '').trim().slice(0, 40) || 'Phone';
    const rights = used.server ? { role: used.role, server: used.server } : { role: 'all' };
    this.save({ phones: [...this.settings.phones, { id, name, key: this.protect(key.toString('base64')), added: Date.now(), seen: Date.now(), ...rights }] });
    this.launcher.emit('notice', { kind: 'ok', text: `Paired: ${name}.` });
    this.changed();
    const only = this.launcher.installed().find((one) => one.id === used.server);
    return seal({ id, computer: only ? `${only.store.data.name} (${os.hostname()})` : os.hostname() }, key); // what the app calls it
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
      const work = this.run(asked, this.settings.phones.find((one) => one.id === body.id));
      let timer;
      const late = await Promise.race([work.then(() => false, () => false), new Promise((resolve) => { timer = setTimeout(resolve, PATIENCE_MS, true); })]);
      clearTimeout(timer);
      if (!late) return reply({ ok: true, value: (await work) ?? null });
      // How it ends is told as a message.
      work.then((value) => this.note('ok', typeof value === 'string' ? value : 'Done.', { phone: body.id }), (error) => this.note('error', words(error), { phone: body.id }));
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

  /** The servers a phone may know about. */
  serversOf(phone) {
    return this.launcher.installed().filter((one) => !phone.server || one.id === phone.server);
  }

  async run({ action, server: id, args }, phone) {
    const given = Array.isArray(args) ? args : [];
    const helper = phone.role === 'helper';
    if (action === 'look') return this.look(phone, id, given[0]);
    if (action === 'page') return this.page(given[0]);
    if (action === 'words') return this.launcher.words();
    if (action === 'link' && !helper) {
      if (!Object.hasOwn(this.links, given[0])) throw new UserError('Unknown page.');
      return this.links[given[0]];
    }
    const server = this.serversOf(phone).find((one) => one.id === id);
    if (!server) throw new UserError('This server is not in the launcher any more.');
    if (helper && (!HELPER.has(action) || (action === 'player' && given[0] !== 'kick'))) throw new UserError('You may not do this. Ask whoever runs the server.');
    if (action === 'lines') return server.server.lines.slice(-LOG_LINES);
    if (!Object.hasOwn(this.actions, action)) throw new UserError('This only works on the computer.');
    return this.actions[action](server, ...given);
  }

  /** Everything the page draws, asked every moment. Sent only when it is not what the phone already has. */
  look(phone, id, { tag, notice } = {}) {
    const all = this.serversOf(phone);
    const { opened } = this.launcher;
    const server = all.find((one) => one.id === id) || (all.length === 1 ? all[0] : id === undefined && all.includes(opened) ? opened : null);
    const everything = {
      ...this.launcher.snapshot(server), canUpdate: false, google: null, computer: os.hostname(),
      deckSteps: deck.STEPS.map((one) => ({ ...one, options: one.options && Object.entries(one.options) })), deckColours: deck.COLOURS, deckIcons: deck.ICONS, deckMax: deck.MAX_STEPS,
    };
    const helper = phone.role === 'helper';
    const state = {
      ...(helper ? forHelper(everything) : everything),
      servers: everything.servers.filter((one) => all.some((mine) => mine.id === one.id)).map((one) => (helper ? { id: one.id, name: one.name, state: one.state, minecraft: one.minecraft } : one)),
      // What a button types is for those who may change it.
      deck: (server?.deck() || []).map((one) => ({ ...one, onServer: one.steps[0].do === 'server', ...(helper && { steps: [] }) })),
      phone: { role: phone.role || 'all', only: Boolean(phone.server) },
    };
    const now = crypto.createHash('sha1').update(JSON.stringify(state)).digest('base64');
    const mine = (one) => (one.phone ? one.phone === phone.id : !phone.server || one.server === phone.server);
    return {
      tag: now, ...(now !== tag && { state }), progress: server?.busy ? this.progress : null, notice: this.noticed,
      notices: (Number.isInteger(notice) ? this.notices.filter((one) => one.number > notice && mine(one)) : []).map(({ kind, text }) => ({ kind, text })),
    };
  }

  /** The page itself, for the app that is used from outside. Sent once for each version of the launcher. */
  page(known) {
    this.parts ||= parts();
    return known === this.parts.tag ? { tag: known } : this.parts;
  }
}

/** The rest is left out, so that something new in the state is not shown to invited people by mistake. */
function forHelper(state) {
  const seen = Object.fromEntries(HELPER_SEES.filter((key) => key in state).map((key) => [key, state[key]]));
  if (!state.open) return seen;
  return {
    ...seen, deckSteps: [], waitingSettings: {},
    settings: { 'max-players': state.settings['max-players'], difficulty: state.settings.difficulty },
    friends: { phase: state.friends?.phase, address: state.friends?.address }, addresses: { lan: [], port: 0 },
    features: state.features?.filter((one) => ['troll', 'worlds'].includes(one.id)),
  };
}

/** The scripts and styles of phone/index.html in their order, without what the app has itself. */
function parts() {
  const known = files();
  const html = fs.readFileSync(known['/'], 'utf8');
  const text = (address) => fs.readFileSync(known[address], 'utf8');
  const inside = {
    body: html.slice(html.indexOf('<body>') + 6, html.indexOf('<script')).trim(),
    styles: [...html.matchAll(/<link rel="stylesheet" href="([^"]+)"/g)].map(([, address]) => text(address)),
    scripts: [...html.matchAll(/<script src="([^"]+)"/g)].map(([, address]) => address).filter((address) => !['/nacl.js', '/phone/link.js'].includes(address)).map((address) => `${text(address)}\n//# sourceURL=${address}\n`),
    logo: `data:image/svg+xml;base64,${fs.readFileSync(known['/logo.svg']).toString('base64')}`,
  };
  return { tag: crypto.createHash('sha256').update(JSON.stringify(inside)).digest('hex'), ...inside };
}

function listen(answer, port, address) {
  const server = http.createServer((request, response) => {
    answer(request, response).catch((error) => {
      console.error(error);
      if (!response.headersSent) response.writeHead(500, HEADERS);
      response.end();
    });
  });
  server.maxConnections = 100;
  server.requestTimeout = 30_000;
  server.headersTimeout = 10_000;
  return new Promise((resolve, reject) => {
    server.once('error', reject);
    server.listen(port, address, () => {
      server.off('error', reject);
      server.on('error', (error) => console.error(error));
      resolve(server);
    });
  });
}

async function close(server) {
  if (!server) return;
  server.closeAllConnections();
  await new Promise((resolve) => { server.close(resolve); });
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

module.exports = { ALLOWED, HELPER, PhoneControl, isNear, open, seal };
