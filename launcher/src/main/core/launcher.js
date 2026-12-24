'use strict';

const { EventEmitter } = require('node:events');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const categories = require('./categories');
const discord = require('./discord');
const hosts = require('./hosts');
const importing = require('./importing');
const paper = require('./paper');
const themes = require('./themes');
const worlds = require('./worlds');
const { GameServer, memoryLimits } = require('./game-server');
const { UserError } = require('./net');
const { Store } = require('./store');

/**
 * Everything the app does, without any window: the list of servers, which one is open, and setting up another.
 * What concerns one server is in GameServer. Emits "state" (the snapshot), "line" (console of the open server),
 * "lines" (another server was opened), "progress" ({ step, done, total } or null) and "notice" ({ kind, text }).
 */
class Launcher extends EventEmitter {
  /**
   * @param {{ dataDir: string, version: string, bundledPlugin: string, protect: (text: string) => string,
   *   reveal: (text: string) => string }} options
   */
  constructor(options) {
    super();
    this.options = options;
    this.version = options.version;
    this.store = new Store(path.join(options.dataDir, 'launcher.json'));
    this.servers = new Map();
    this.opened = null;
    this.installing = null;
    this.setupBot = null; // a checked token, until the server it is for exists
    for (const record of this.store.records()) this.adopt(record);
    const ready = this.installed();
    if (ready.length === 1) this.opened = ready[0];
  }

  adopt(record) {
    const server = new GameServer(record, { ...this.options, portUser: (port) => this.portUser(port, server) });
    this.servers.set(server.id, server);
    server.on('state', () => this.changed());
    server.on('line', (line) => server === this.opened && this.emit('line', line));
    server.on('progress', (progress) => server === (this.installing || this.opened) && this.emit('progress', progress));
    server.on('notice', ({ kind, text }) => {
      this.emit('notice', { kind, text: server === this.opened || server === this.installing ? text : `${server.store.data.name}: ${text}` });
    });
    return server;
  }

  installed() {
    return [...this.servers.values()].filter((server) => server.store.data.installed);
  }

  /** The name of another server that is on and uses this port. */
  portUser(port, asking) {
    return this.installed().find((one) => one !== asking && one.server.state !== 'stopped' && one.port() === port)?.store.data.name || null;
  }

  changed() {
    this.emit('state', this.snapshot());
  }

  snapshot() {
    return {
      version: this.version,
      app: this.preferences(),
      themes: themes.THEMES,
      platform: process.platform,
      memory: memoryLimits(),
      hosts,
      categories: categories.list,
      worldKinds: worlds.KINDS,
      servers: this.installed().map((server) => server.summary()),
      installing: Boolean(this.installing),
      open: this.opened?.id || null,
      ...this.opened?.snapshot(),
    };
  }

  /** What counts for the launcher itself, whichever server is open. */
  preferences() {
    const saved = this.store.data.app || {};
    return { theme: themes.theme(saved.theme).id, developer: saved.developer === true };
  }

  setPreferences(changes) {
    const next = this.preferences();
    if (changes?.theme !== undefined) {
      if (!themes.THEMES.some((one) => one.id === changes.theme)) throw new UserError('Unknown theme.');
      next.theme = changes.theme;
    }
    if (changes?.developer !== undefined) next.developer = changes.developer === true;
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

  /** Takes a server off the list. Its folder stays. */
  forget(id) {
    const server = this.servers.get(id);
    if (!server) throw new UserError('Unknown server.');
    if (server.server.state !== 'stopped' || server.busy) throw new UserError('Stop the server first.');
    this.servers.delete(id);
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

  unfinished(root) {
    return [...this.servers.values()].find((server) => server.store.data.root === root && !server.store.data.installed);
  }

  inspect(folder) {
    if (this.installed().some((server) => [server.store.data.root, server.store.serverDir].includes(folder))) throw new UserError('This server is already in the launcher.');
    return importing.inspect(folder);
  }

  /** Checks a token for the server that is being set up. */
  async prepareBot(token) {
    this.setupBot = await discord.check(token);
    return { bot: this.setupBot.bot, missing: this.setupBot.missing };
  }

  dropSetupBot() {
    this.setupBot = null;
  }

  async install(options) {
    if (this.installing) throw new UserError('Another server is being set up. Wait until it is finished.');
    const before = this.unfinished(options.root);
    // An interrupted attempt goes on where it was, unless it was for something else.
    const ours = Boolean(before) && before.store.data.from === (options.from || null);
    const plan = (before || new GameServer({ data: {} }, this.options)).plan(options);
    if (this.installed().some((server) => server.store.data.root === plan.root)) throw new UserError('Another server of yours is in this folder. Choose a new one.');
    const server = before || this.adopt(this.store.add({ name: plan.name }));
    this.installing = server;
    try {
      await server.install(plan, { bot: this.setupBot, ours });
      this.setupBot = null;
    } catch (error) {
      // Nothing was placed yet, so there is nothing to go on with later.
      if (!server.store.data.root) {
        this.servers.delete(server.id);
        this.store.remove(server.id);
      }
      throw error;
    } finally {
      this.installing = null;
      this.emit('progress', null);
      this.changed();
    }
    this.open(server.id);
  }

  cancelInstall() {
    this.installing?.cancel();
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
    return [...this.servers.values()].some((server) => server.busy);
  }

  /** Stops every server and gives up what is still being done. */
  async close() {
    for (const server of this.servers.values()) {
      server.quitting = true;
      server.cancel();
    }
    await Promise.all(this.running().map((server) => server.stop()));
  }
}

module.exports = { Launcher };
