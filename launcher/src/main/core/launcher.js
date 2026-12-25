'use strict';

const { EventEmitter } = require('node:events');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const archive = require('./archive');
const categories = require('./categories');
const discord = require('./discord');
const drive = require('./drive');
const hosts = require('./hosts');
const importing = require('./importing');
const ownWorld = require('./own-world');
const paper = require('./paper');
const themes = require('./themes');
const languages = require('./languages');
const remove = require('./remove');
const places = require('./places');
const setups = require('./setups');
const turns = require('./turns');
const worlds = require('./worlds');
const { Friends } = require('./friends');
const { GameServer, memoryLimits } = require('./game-server');
const { Google } = require('./google');
const { UserError } = require('./net');
const { portIsFree } = require('./server');
const { Store } = require('./store');

/** What an unfinished copy of a shared server is recognised by. */
const sharedFrom = (place) => `shared ${JSON.stringify(place)}`;

/**
 * Everything the app does, without any window: the list of servers, which one is open, and setting up another.
 * What concerns one server is in GameServer. Emits "state" (the snapshot), "line" (console of the open server),
 * "lines" (another server was opened), "progress" ({ step, done, total } or null) and "notice" ({ kind, text }).
 */
/** Keys for saying something to the players while the game is in front; none until chosen. */
const LIVE_KEYS = ['', 'F8', 'F9', 'CommandOrControl+Alt+L'];

class Launcher extends EventEmitter {
  /**
   * @param {{ dataDir: string, version: string, bundledPlugin: string, protect: (text: string) => string,
   *   reveal: (text: string) => string, openPage?: (url: string) => void, googleClient?: { id?: string, secret?: string } }} options
   */
  constructor(options) {
    super();
    this.options = options;
    this.version = options.version;
    this.canUpdate = options.canUpdate === true;
    this.store = new Store(path.join(options.dataDir, 'launcher.json'));
    this.google = new Google({ client: options.googleClient, store: this.store, protect: options.protect, reveal: options.reveal, openPage: options.openPage, changed: () => this.changed() });
    this.incoming = path.join(options.dataDir, 'incoming'); // where a server that came as a file is unpacked
    this.servers = new Map();
    this.opened = null;
    this.installing = null;
    this.friends = new Friends({
      store: this.store, servers: () => this.installed(), folder: path.join(options.dataDir, 'playit'), openPage: options.openPage,
    });
    this.friends.on('state', () => this.changed());
    this.friends.on('notice', (notice) => this.emit('notice', notice));
    this.setupBot = null; // a checked token, until the server it is for exists
    for (const record of this.store.records()) this.adopt(record);
    const ready = this.installed();
    if (ready.length === 1) this.opened = ready[0];
    this.clearIncoming();
  }

  adopt(record) {
    const server = new GameServer(record, { ...this.options, google: this.google, portUser: (port) => this.portUser(port, server), bedrockSettings: () => this.bedrockSettings(server) });
    this.servers.set(server.id, server);
    server.on('state', () => this.changed());
    server.server.on('state', () => this.friends.sync());
    server.on('ready', () => this.emit('ready', { name: server.store.data.name, took: server.store.data.startMs }));
    server.on('bedrock', () => {
      for (const one of this.installed()) if (one !== server && one.server.state === 'stopped') one.borrowBedrock();
    });
    server.on('line', (line) => server === this.opened && this.emit('line', line));
    server.on('record', (id) => server === this.opened && this.emit('record', id));
    server.on('progress', (progress) => server === (this.installing || this.opened) && this.emit('progress', progress));
    server.on('notice', ({ kind, text }) => {
      this.emit('notice', { server: server.id, kind, text: server === this.opened || server === this.installing ? text : `${server.store.data.name}: ${text}` });
    });
    return server;
  }

  installed() {
    return [...this.servers.values()].filter((server) => server.store.data.installed);
  }

  /** The settings from playit.gg that were copied for another server count for this one too, with the same address. */
  bedrockSettings(asking) {
    for (const one of this.installed()) {
      const { bedrockTunnel } = one.store.data;
      const settings = one !== asking && bedrockTunnel && one.bedrock().online && one.bedrockOnline();
      if (settings) return { settings, tunnel: bedrockTunnel };
    }
    return null;
  }

  /** The name of another server that is on and uses this port. */
  portUser(port, asking) {
    return this.installed().find((one) => one !== asking && one.server.state !== 'stopped' && one.port() === port)?.store.data.name || null;
  }

  /** Why the open server could not start on its port, with a free one to move to. Null when it is free. */
  async portClash() {
    const { current } = this;
    const port = current.port();
    const on = this.installed().find((one) => one !== current && one.server.state !== 'stopped' && one.port() === port);
    if (!on && await portIsFree(port)) return null;
    // Not a port of any server here, also of one that is off now, so that they do not meet again.
    const taken = new Set(this.installed().map((one) => one.port()));
    let free = 25565;
    while (taken.has(free) || !(await portIsFree(free))) free++;
    return { port, free, id: on?.id || null, other: on?.store.data.name || null };
  }

  /** Stops one server, also when another is open. */
  async stopServer(id) {
    const server = this.installed().find((one) => one.id === id);
    if (!server) throw new UserError('Unknown server.');
    await server.stop();
  }

  changed() {
    this.emit('state', this.snapshot());
  }

  /** What a page draws: the launcher's own window its open server, a phone the one it looks at. */
  snapshot(server = this.opened) {
    return {
      version: this.version,
      canUpdate: this.canUpdate,
      app: this.preferences(),
      themes: themes.THEMES,
      languages: this.languages,
      platform: process.platform,
      memory: memoryLimits(),
      lastOwner: this.installed().map((one) => one.store.data.owner).find(Boolean) || '',
      hosts,
      categories: categories.list,
      worldKinds: worlds.KINDS,
      worldExtras: worlds.EXTRAS,
      twists: worlds.TWISTS,
      servers: this.installed().map((server) => server.summary()),
      removed: this.store.hidden().map((one) => ({ id: one.id, name: one.name, minecraft: one.paper?.version, root: one.root, there: fs.existsSync(one.root || '') })),
      installing: Boolean(this.installing),
      receiving: Boolean(this.receiving),
      google: { offered: this.google.offered, account: this.google.account, name: this.google.name, waiting: Boolean(this.google.waiting) },
      open: server?.id || null,
      ...server?.snapshot(),
      friends: server && this.friends.snapshot(server),
    };
  }

  /** Looked up once: the folders only change with a new launcher. */
  get languages() {
    this.languageList ||= languages.list();
    return this.languageList;
  }

  /** What the chosen language says, by English text. */
  words() {
    return languages.words(this.preferences().language || 'en');
  }

  /** What counts for the launcher itself, whichever server is open. */
  preferences() {
    const saved = this.store.data.app || {};
    const language = this.languages.some((one) => one.id === saved.language) ? saved.language : null; // null: not chosen yet
    return { theme: themes.theme(saved.theme).id, language, tray: saved.tray === true, liveKey: LIVE_KEYS.includes(saved.liveKey) ? saved.liveKey : '' };
  }

  setPreferences(changes) {
    const next = this.preferences();
    if (changes?.liveKey !== undefined) {
      if (!LIVE_KEYS.includes(changes.liveKey)) throw new UserError('Unknown setting.');
      next.liveKey = changes.liveKey;
    }
    if (changes?.theme !== undefined) {
      if (!themes.THEMES.some((one) => one.id === changes.theme)) throw new UserError('Unknown theme.');
      next.theme = changes.theme;
    }
    if (changes?.language !== undefined) {
      if (!this.languages.some((one) => one.id === changes.language)) throw new UserError('Unknown language.');
      next.language = changes.language;
    }
    if (changes?.tray !== undefined) next.tray = changes.tray === true;
    this.store.data.app = next;
    this.store.save();
    this.changed();
    return next;
  }

  /** The server the window shows. */
  get current() {
    if (!this.opened) throw new UserError('Open a server first.');
    return this.opened;
  }

  /** Shows another server, or the list with null. What runs goes on running. */
  open(id) {
    const server = id === null ? null : this.installed().find((one) => one.id === id);
    if (server === undefined) throw new UserError('Unknown server.');
    this.opened = server;
    this.emit('lines', server?.server.lines || []);
    this.changed();
  }

  /** A server that may leave the list: it is off, and nobody waits for it. */
  idle(id) {
    const server = this.installed().find((one) => one.id === id);
    if (!server) throw new UserError('Unknown server.');
    if (server.server.state !== 'stopped' || server.busy) throw new UserError('Stop the server first.');
    if (server.store.data.shared?.nonce) throw new UserError('Give the server back first, so that your friends can go on. See the Share page.');
    return server;
  }

  /** Takes a server off the list. Its folder stays, and so does what the launcher knows, see bringBack(). */
  forget(id) {
    const server = this.idle(id);
    this.takeOff(server);
    this.store.hide(id);
    if (this.opened === server) this.open(null);
    else this.changed();
  }

  /** Its address goes too: a free playit.gg account has room for only a few. */
  takeOff(server) {
    this.friends.drop(server);
    server.store.set({ online: false, tunnel: null, bedrockTunnel: null, bedrockStale: server.store.data.bedrockStale || Boolean(server.store.data.bedrockTunnel) });
    this.servers.delete(server.id);
  }

  bringBack(id) {
    const known = this.store.hidden().find((one) => one.id === id);
    if (!known) throw new UserError('Unknown server.');
    if (!fs.existsSync(path.join(known.root, 'server'))) throw new UserError(`The folder ${known.root} is not there any more. If it was moved, choose Add a server, then Bring in a server you have.`);
    if (this.installed().some((one) => one.store.data.root === known.root)) throw new UserError('Another server of yours is in this folder now.');
    this.adopt(this.store.unhide(id));
    this.changed();
  }

  /** For one whose folder is gone. */
  dropRemoved(id) {
    this.store.dropHidden(id);
    this.changed();
  }

  /** Every folder that has to stay when this server is deleted. */
  others(server) {
    const { data } = server.store;
    const rest = [...this.store.data.servers, ...this.store.hidden()].filter((one) => one.id !== server.id);
    return [this.options.dataDir, data.from, data.shared?.place?.folder, ...rest.flatMap((one) => [one.root && path.join(one.root, 'server'), one.root && path.join(one.root, 'backups'), one.shared?.place?.folder])];
  }

  /** What deleting would free, in bytes. Throws when it would be refused anyway. */
  async sizeOnDisk(id) {
    const server = this.idle(id);
    const sizes = await Promise.all(remove.parts(server.store.data, this.others(server), os.homedir()).map(remove.sizeOf));
    return { bytes: sizes.reduce((sum, one) => sum + one, 0), root: server.store.data.root, backups: server.snapshot().backups.length };
  }

  /** Deletes a server with its worlds and backups. `word` is what the user typed to confirm. */
  async deleteServer(id, word) {
    const server = this.idle(id);
    if (String(word).trim().toLowerCase() !== remove.WORD) throw new UserError(`Type ${remove.WORD} to confirm.`);
    if (server.store.data.shared) throw new UserError('Stop sharing this server first. See the Share page.');
    const { root } = server.store.data;
    const folders = remove.parts(server.store.data, this.others(server), os.homedir());
    // Nothing may start it, or begin a backup, while it goes.
    await server.job('delete', () => remove.erase(folders, root));
    this.takeOff(server);
    this.store.remove(id);
    if (this.opened === server) this.open(null);
    else this.changed();
  }

  // ---- setting up ----------------------------------------------------------------------------------

  versions() {
    return paper.listVersions();
  }

  /** A folder of its own for each server, with a name every system and Java can handle. */
  suggestRoot(name, from = null) {
    const plain = String(name || '').normalize('NFKD').replace(/[^A-Za-z0-9 _-]/g, '').replace(/\s+/g, ' ').trim().slice(0, 40).trim();
    const base = !plain || /^(con|prn|aux|nul|com\d|lpt\d)$/i.test(plain) ? `${plain} server`.trim() : plain;
    const taken = (folder) => fs.existsSync(folder) && fs.readdirSync(folder).length > 0;
    for (let i = 1; ; i++) {
      const folder = path.join(os.homedir(), 'Cubora', i === 1 ? base : `${base} ${i}`);
      if (!taken(folder) || this.unfinished(folder)?.store.data.from === from) return folder;
    }
  }

  /** Told when the folder is chosen, not only at Install. */
  checkRoot(root) {
    const serverDir = path.join(root, 'server');
    if (!this.unfinished(root) && fs.existsSync(serverDir) && fs.readdirSync(serverDir).length) {
      throw new UserError(`${serverDir} already has files in it. Choose another folder.`);
    }
  }

  unfinished(root) {
    return [...this.servers.values()].find((server) => server.store.data.root === root && !server.store.data.installed);
  }

  inspect(folder) {
    if (this.installed().some((server) => [server.store.data.root, server.store.serverDir].includes(folder))) throw new UserError('This server is already in the launcher.');
    return importing.inspect(folder);
  }

  /** Unpacks a server that came as one file, from a hosting provider or another launcher, and looks at it. */
  async unpackServer(file) {
    if (this.installing || this.receiving) throw new UserError('Wait until the current task is finished.');
    this.receiving = new AbortController();
    this.changed();
    try {
      await this.clearIncoming();
      const folder = path.join(this.incoming, String(Date.now()));
      await archive.unpack(file, folder, { signal: this.receiving.signal, onProgress: (done, total) => this.emit('progress', { step: 'unpack', done, total }) });
      const from = await archive.findServer(folder);
      if (!from) throw new UserError('There is no server in this file. It must have the file server.properties in it.');
      return { ...await importing.inspect(from), from };
    } catch (error) {
      await this.clearIncoming();
      throw error;
    } finally {
      this.receiving = null;
      this.emit('progress', null);
      this.changed();
    }
  }

  /** A world of the user's own, from a zip or tar.gz. It waits in a folder of its own until it is copied. */
  async unpackWorld(file) {
    if (this.installing || this.receiving) throw new UserError('Wait until the current task is finished.');
    this.receiving = new AbortController();
    this.changed();
    try {
      const incoming = path.join(this.options.dataDir, 'incoming-world');
      await fs.promises.rm(incoming, { recursive: true, force: true });
      await archive.unpack(file, incoming, { signal: this.receiving.signal, onProgress: (done, total) => this.emit('progress', { step: 'unpack', done, total }) });
      return await ownWorld.inspect(incoming);
    } finally {
      this.receiving = null;
      this.emit('progress', null);
      this.changed();
    }
  }

  /** An installation that was interrupted may still need what was unpacked. */
  async clearIncoming() {
    if ([...this.servers.values()].some(({ store: { data } }) => !data.installed && data.from?.startsWith(this.incoming))) return;
    await fs.promises.rm(this.incoming, { recursive: true, force: true }).catch(() => {});
  }

  /** A setup somebody shared, as a code or the text of its file. */
  readSetup(text) {
    return setups.read(text);
  }

  // ---- servers that friends run in turns -----------------------------------------------------------

  /** Tells what is in a shared place, before joining it. */
  async inspectShared(place) {
    const state = turns.check(await places.open(place, this.google).read());
    if (!state) throw new UserError('There is no shared server in this folder. Choose the folder your friend shared, and wait until it has synced.');
    const { name, holder, world } = state;
    return { name, minecraft: world.minecraft, size: world.size, by: world.by, at: world.at, holder: holder?.name || null, address: holder?.address || null, place, from: sharedFrom(place) };
  }

  usesGoogle() {
    return [...this.servers.values()].some(({ store: { data } }) => data.shared?.place.kind === 'google');
  }

  /** Joining a server on Google Drive: the browser asks for the account and shows the servers shared with it. The code
   * a friend sent is only needed when Google does not show the server by itself. */
  async joinOnGoogle(code = null) {
    const pick = code ? { file_ids: turns.fileOf(code) } : { mimetypes: drive.TYPE };
    const file = await this.google.signIn({ pick, stay: this.usesGoogle() });
    this.changed();
    return this.inspectShared({ kind: 'google', file });
  }

  async signIn() {
    await this.google.signIn({ stay: this.usesGoogle() });
    this.changed();
  }

  async signOut() {
    if (this.usesGoogle()) throw new UserError('A shared server still needs this Google account. Stop sharing it here first.');
    await this.google.signOut();
    this.changed();
  }

  /** All it takes to let a friend run the open server too: signs in and sends the server first, where that is needed. */
  async shareWith(email) {
    const { current } = this;
    const friend = drive.cleanEmail(email);
    if (!this.google.account) await this.signIn();
    if (!current.store.data.shared) await this.shareOnDrive(current);
    const place = this.sharedPlace(current);
    await drive.invite(this.google, place, friend, { name: current.store.data.name, code: turns.inviteCode(place.file) });
  }

  async shareOnDrive(server) {
    const place = await drive.createPlace(this.google, server.store.data.name);
    try {
      await server.share(place, this.google.name);
    } catch (error) {
      if (!server.store.data.shared) await drive.dropPlace(this.google, place).catch(() => {});
      throw error;
    }
  }

  /** Turns that were cut off when the launcher or the computer was ended are given back now. */
  async recoverShared() {
    await Promise.all(this.installed().map((server) => server.recoverShared()));
  }

  /** For what only the one who shared the server can do: letting people in and out. */
  sharedPlace(server = this.current) {
    const { place } = server.store.data.shared || {};
    if (!place?.owner) throw new UserError('Only the one who shared this server on Google Drive can do this.');
    return place;
  }

  people() {
    return drive.people(this.google, this.sharedPlace());
  }

  uninvite(id) {
    return drive.uninvite(this.google, this.sharedPlace(), id);
  }

  /** Checks a token for the server that is being set up. */
  async prepareBot(token) {
    this.setupBot = await discord.check(token);
    return { bot: this.setupBot.bot, missing: this.setupBot.missing };
  }

  /** Where the bot of the setup is invited to a Discord server. */
  setupInvite(smaller) {
    if (!this.setupBot) throw new UserError('Check the token first.');
    return discord.inviteUrl(this.setupBot.bot.id, smaller);
  }

  dropSetupBot() {
    this.setupBot = null;
  }

  async install(options) {
    if (this.installing) throw new UserError('Another server is being set up. Wait until it is finished.');
    let state = null;
    if (options.shared) {
      state = turns.check(await places.open(options.shared.place, this.google).read());
      if (!state) throw new UserError('The shared server is not there any more.');
      if (!String(options.shared.me || '').trim()) throw new UserError('Enter your name, so that your friends see who runs the server.');
      options = { ...options, name: state.name, version: state.world.minecraft, from: sharedFrom(options.shared.place) };
    }
    const before = this.unfinished(options.root);
    // An interrupted attempt goes on where it was, unless it was for something else.
    const ours = Boolean(before) && before.store.data.from === (options.from || null);
    const plan = (before || new GameServer({ data: {} }, this.options)).plan(options);
    if (this.installed().some((server) => server.store.data.root === plan.root)) throw new UserError('Another server of yours is in this folder. Choose a new one.');
    const server = before || this.adopt(this.store.add({ name: plan.name }));
    this.installing = server;
    try {
      if (state) await server.join(plan, { ...options.shared, state, ours });
      else await server.install(plan, { bot: this.setupBot, ours });
      this.setupBot = null;
      await fs.promises.rm(path.join(this.options.dataDir, 'incoming-world'), { recursive: true, force: true }).catch(() => {});
    } catch (error) {
      // Nothing was placed yet, so there is nothing to go on with later.
      if (!server.store.data.root) {
        this.servers.delete(server.id);
        this.store.remove(server.id);
      }
      throw error;
    } finally {
      this.installing = null;
      this.clearIncoming();
      this.emit('progress', null);
      this.changed();
    }
    this.open(server.id);
  }

  cancelInstall() {
    this.installing?.cancel();
    this.receiving?.abort();
  }

  /** For hosting providers: just the plugin, saved where the user wants it. */
  async savePlugin(target) {
    const { bundledPlugin } = this.options;
    if (!fs.existsSync(bundledPlugin)) throw new UserError('This launcher was built without the Cubora plugin.');
    await fs.promises.copyFile(bundledPlugin, target);
  }

  // ---- closing the app -----------------------------------------------------------------------------

  running() {
    return this.installed().filter((server) => server.server.state !== 'stopped');
  }

  busy() {
    return Boolean(this.receiving) || [...this.servers.values()].some((server) => server.busy);
  }

  /** Stops every server and gives up what is still being done. */
  async close() {
    for (const server of this.servers.values()) {
      server.quitting = true;
      server.cancel();
    }
    this.receiving?.abort();
    this.google.cancel();
    await Promise.all(this.running().map((server) => server.stop()));
    await this.friends.close();
    // A shared world goes to the others before the launcher is gone.
    await Promise.all([...this.servers.values()].map((server) => server.handing));
  }
}

module.exports = { Launcher };
