'use strict';

const { EventEmitter } = require('node:events');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const archive = require('./archive');
const backups = require('./backups');
const bedrock = require('./bedrock');
const categories = require('./categories');
const deck = require('./deck');
const discord = require('./discord');
const discordSettings = require('./discord-settings');
const features = require('./features');
const heads = require('./heads');
const report = require('./report');
const importing = require('./importing');
const load = require('./load');
const memoryTable = require('./memory-table');
const kit = require('./kit');
const modrinth = require('./modrinth');
const ownWorld = require('./own-world');
const paper = require('./paper');
const plugins = require('./plugins');
const properties = require('./properties');
const releases = require('./releases');
const resourcePack = require('./resource-pack');
const setups = require('./setups');
const sounds = require('./sounds');
const stats = require('./stats');
const world = require('./world');
const worlds = require('./worlds');
const { ensureJava } = require('./java');
const oldName = require('./old-name');
const { UserError, download, sha256 } = require('./net');
const { Server, portIsFree } = require('./server');
const { Turns } = require('./turns');

const DAY = 24 * 60 * 60 * 1000;
const GB = 1024;
const PLAYER = /^\.?[A-Za-z0-9_]{1,17}$/;
const MAX_CRASHES = 3;
// What Cubora answers to "password code <name>".
const LOGIN_ANSWER = /^Cubora login (?:code for \S+: ([A-Z0-9]+)|failed: (.*))$/;
// What the plugin writes once its bot is on a Discord server. Anchored, so chat can not fake it.
const BEDROCK_READY = /\[Geyser-Spigot\] Registered with the external signaling service/;
const BOT_ONLINE = /^\[[^\]]*INFO\]: \[Cubora\] (Bot is in [1-9]\d* server|Registered \d+ slash commands in )/;
/* What a command answered. Not what players write or do, and not what came from other threads of the server. */
const CONSOLE_ANSWER = /^\[[\d:]+ INFO\]: (?:System chat: )?(?:\[Cubora\] )?(?!<|\[|\S+\[\/|\S+ (?:lost connection|joined the game|left the game))(.+)$/;
const ANSWER_MS = 600; // how long to wait for it
const VANILLA = 'vanilla'; // the profile of Cubora that switches every extra off

// What each command does to the lists. Used to show what waits for the next start.
const LIST_CHANGES = {
  'whitelist add': ['whitelist', true], 'whitelist remove': ['whitelist', false],
  op: ['operators', true], deop: ['operators', false], ban: ['banned', true], pardon: ['banned', false],
};

// What "Yes" to moderation switches on in the game, and what "No" switches off on the bot's side.
const MODERATION = ['moderation', 'chatfilter', 'reports'];
const BOT_MODERATION = ['automod', 'cases', 'antiraid'];

/** The settings of server.properties the launcher shows. Everything else in that file is left alone. */
const SERVER_SETTINGS = {
  motd: { type: 'text', max: 120 },
  'max-players': { type: 'number', min: 1, max: 1_000_000 },
  difficulty: { type: 'choice', options: ['peaceful', 'easy', 'normal', 'hard'] },
  gamemode: { type: 'choice', options: ['survival', 'creative', 'adventure'] },
  'white-list': { type: 'switch' },
  'view-distance': { type: 'number', min: 3, max: 32 },
  'simulation-distance': { type: 'number', min: 3, max: 32 },
  'server-port': { type: 'number', min: 1024, max: 65535 },
  // "default" is what Minecraft uses while its file does not say, which is so until the first start.
  'force-gamemode': { type: 'switch', default: 'false' },
  hardcore: { type: 'switch', default: 'false' },
  'allow-flight': { type: 'switch', default: 'false' },
  'spawn-protection': { type: 'number', min: 0, max: 1000, default: '16' },
  'generate-structures': { type: 'switch', default: 'true' },
  'player-idle-timeout': { type: 'number', min: 0, max: 1440, default: '0' },
  'hide-online-players': { type: 'switch', default: 'false' },
  // A game rule since Minecraft 1.21.9, so it is only offered where the file still has it.
  pvp: { type: 'switch' },
  // Off, everyone can join with any name. The page that switches it says so and offers password login.
  'online-mode': { type: 'switch', default: 'true' },
};

function memoryLimits() {
  const total = Math.floor(os.totalmem() / 1024 / 1024);
  const max = Math.max(2 * GB, Math.floor((total - 2 * GB) / 512) * 512);
  // Infinity does not survive the way to the window.
  const share = memoryTable.share(total);
  const most = Math.min(max, share.server * GB);
  const table = memoryTable.TABLE.map(({ players, mb }) => ({ players: Number.isFinite(players) ? players : null, mb: Math.min(most, mb) }));
  const threads = os.availableParallelism();
  const capacity = memoryTable.capacity(total, threads);
  return { total, min: GB, max, suggested: Math.min(most, memoryTable.recommended(10)), table, capacity, share, estimates: memoryTable.estimates(threads) };
}

/** The text of a server list line as a plain name: without colour codes. */
function cleanLabel(text) {
  return String(text ?? '').replace(/[§&][0-9a-fk-orx]/gi, '').replace(/[\u0000-\u001f\u007f]/g, ' ').trim().slice(0, 60);
}

function lanAddresses() {
  const found = [];
  for (const [name, list] of Object.entries(os.networkInterfaces())) {
    if (/docker|veth|vEthernet|vmnet|virbr|vboxnet|br-|tun|tap|utun/i.test(name)) continue;
    for (const one of list) if (one.family === 'IPv4' && !one.internal && !one.address.startsWith('169.254.')) found.push(one.address);
  }
  return found;
}

/**
 * Installed from the Microsoft Store, Windows moves what Java puts into AppData, its temporary folder too. The small
 * socket files Java talks to itself with don't survive that, and the server would not start. So they go elsewhere.
 */
function storeFlags(fromStore = process.windowsStore) {
  if (!fromStore) return [];
  const folder = path.join(os.homedir(), 'Cubora', '.temp');
  fs.mkdirSync(folder, { recursive: true });
  return [`-Djdk.net.unixdomain.tmpdir=${folder}`];
}

/**
 * One server the launcher looks after: its files, its process and what waits for its next start. Emits "state"
 * (something to redraw), "line" (console), "progress" ({ step, done, total } or null) and "notice"
 * ({ kind: ok|warn|error, text }).
 */
/** What Cubora prints once nobody is turned away any more. From the start of the line, so that chat can't say it. */
const READY = /^\[[\d:]+ INFO\]: (?:\[Cubora\] )?Cubora is ready: players can join\.$/;
/** How long to wait for that line: with the Cubora this launcher brought, and with one that may not know it. */
const READY_WAIT = { ours: 5 * 60_000, other: 15_000 };
/** A guess until the launcher has seen this server start. */
const FIRST_START_MS = 3 * 60_000;
const START_MS = 60_000;
const WORLD_MS = 45_000;

/** How often the launcher asks whether the lobby is finished. */
const LOBBY_LOOK = 10_000;
/** The largest file with a building, in bytes. */
const MAX_BUILD = 100 * 1024 * 1024;

const OUTLIVED = 'The launcher was closed in the middle of the game, and the game still runs without it. Type /stop in Minecraft, or restart this computer. After that the world is saved for your friends by itself.';

class GameServer extends EventEmitter {
  /**
   * @param {object} store its record in the launcher's memory
   * @param {{ dataDir: string, version: string, bundledPlugin: string, protect: (text: string) => string,
   *   reveal: (text: string) => string, portUser: (port: number) => string | null, google?: object, bedrockSettings?: () => object | null }} app
   */
  constructor(store, { dataDir, version, bundledPlugin, protect, reveal, portUser = () => null, google = null, bedrockSettings = () => null }) {
    super();
    this.bedrockSettings = bedrockSettings;
    this.store = store;
    this.dataDir = dataDir;
    this.version = version;
    this.bundledPlugin = bundledPlugin;
    this.protect = protect;
    this.reveal = reveal;
    this.portUser = portUser;
    this.server = new Server();
    this.turns = new Turns(this, { google });
    this.busy = null;
    this.crashes = [];
    this.updates = null;
    this.rules = {}; // game rule switches, as the running server last said
    this.heads = new Map();
    this.server.on('state', (state) => {
      if (state !== 'running') this.rules = {};
      if (state === 'stopped' || state === 'starting') {
        this.botOnline = false;
        this.toldAddress = null;
        this.bedrockReady = false;
        this.bedrockRestart = false;
        this.saidReady = false;
        this.ready = false;
      }
      if (state === 'stopping') this.ready = false;
      if (state === 'starting') this.expectedMs = this.guessStart();
      if (state === 'running') this.tellAddress();
      if (state === 'starting') this.soundsGiven = sounds.stamp(this.store.serverDir);
      this.changed();
    });
    this.server.on('players', () => this.changed());
    this.server.on('record', (id) => this.emit('record', id));
    this.botOnline = false; // the running plugin has said that its bot is in a Discord server
    this.server.on('line', (line) => {
      if (!this.saidReady && READY.test(line)) {
        this.saidReady = true;
        this.emit('said-ready');
      }
      if (!this.botOnline && BOT_ONLINE.test(line)) {
        this.botOnline = true;
        this.tellAddress();
        this.changed();
      }
      if (!this.bedrockReady && BEDROCK_READY.test(line)) {
        this.bedrockReady = true;
        this.changed();
      }
      this.emit('line', line);
    });
    this.server.on('state', (state) => {
      if (state === 'running') this.afterStart().catch((error) => this.complain(error)).then(() => this.waitForReady());
    });
    this.server.on('exit', (result) => this.afterExit(result));
  }

  get id() {
    return this.store.data.id;
  }

  // ---- what the window sees ------------------------------------------------------------------------

  changed() {
    this.emit('state');
  }

  notice(kind, text) {
    this.emit('notice', { kind, text });
  }

  complain(error) {
    this.notice('error', error instanceof UserError ? error.message : `Something went wrong: ${error.message}`);
  }

  /** What the list of servers shows. */
  summary() {
    const { data } = this.store;
    return {
      id: data.id, name: data.name, root: data.root, minecraft: data.paper?.version, state: this.server.state,
      ready: Boolean(this.ready), players: this.server.players.size, busy: this.busy,
    };
  }

  snapshot() {
    const { data } = this.store;
    const values = properties.read(this.file('server.properties'));
    return {
      id: data.id,
      name: data.name,
      root: data.root,
      memoryMb: data.memoryMb,
      busy: this.busy,
      server: {
        state: this.server.state,
        stuck: this.server.stuck,
        ready: Boolean(this.ready), // players can really join
        expectedMs: this.expectedMs || null, // from the start until then
        first: !data.features,
        startedAt: this.server.startedAt,
        players: [...this.server.players.values()],
      },
      updates: this.updates,
      paper: { version: data.paper.version, build: data.paper.build, java: data.paper.javaMinimum },
      plugin: data.plugin,
      bedrock: { ...this.bedrock(), ready: Boolean(this.bedrockReady), coming: Boolean(this.bedrockComing), waiting: data.pendingBedrock ? data.pendingBedrock.on : null, stale: data.bedrockStale, restart: Boolean(this.bedrockRestart) },
      settings: Object.fromEntries(Object.entries(SERVER_SETTINGS).map(([key, rule]) => [key, values[key] ?? rule.default]).filter(([, value]) => value !== undefined)),
      autoUpdate: data.autoUpdate,
      resourcePack: values['resource-pack'] ? { url: values['resource-pack'], required: values['require-resource-pack'] === 'true' } : null,
      limits: SERVER_SETTINGS,
      restartAfterCrash: data.restartAfterCrash,
      dailyBackup: data.dailyBackup,
      bot: data.bot,
      botOnline: this.botOnline,
      features: data.features,
      waiting: Object.keys(data.pendingSettings).length + data.pendingCommands.length + data.pendingWorlds.length + data.pendingInWorlds.length + (data.pendingProfile ? 1 : 0),
      waitingSettings: data.pendingSettings,
      waitingWorlds: data.pendingWorlds,
      waitingNoLobby: data.pendingNoLobby,
      worlds: data.worlds,
      kit: this.kit || null,
      sounds: { list: sounds.list, voiced: sounds.VOICED, takes: sounds.takes(this.store.serverDir), waiting: this.soundsWait() },
      discordSettings: this.discordSettings || null,
      ...this.people(),
      rules: this.rules,
      addresses: { port: this.port(), lan: lanAddresses() },
      backups: backups.list(this.store.backupDir),
      shared: this.turns.snapshot(),
    };
  }

  writeProperties(changes) {
    properties.write(this.file('server.properties'), changes);
    this.turns.touch();
  }

  port() {
    return Number(properties.read(this.file('server.properties'))['server-port']) || 25565;
  }

  /** False before the first start. The main world has another name on some servers that were brought in. */
  hasWorld() {
    return fs.existsSync(this.file(properties.read(this.file('server.properties'))['level-name'] || 'world'));
  }

  file(...parts) {
    return path.join(this.store.serverDir, ...parts);
  }

  entries(file) {
    try {
      return JSON.parse(fs.readFileSync(this.file(file), 'utf8')).filter((entry) => typeof entry?.name === 'string' && entry.name);
    } catch {
      return [];
    }
  }

  /** The three lists, with what waits for the next start, and everyone this server has heard of. */
  people() {
    const byName = (list) => new Map(list.map((name) => [name.toLowerCase(), name]));
    const names = (file) => byName(this.entries(file).map((entry) => entry.name));
    const lists = { whitelist: names('whitelist.json'), operators: names('ops.json'), banned: names('banned-players.json') };
    for (const command of this.store.data.pendingCommands) {
      const space = command.lastIndexOf(' ');
      const [list, add] = LIST_CHANGES[command.slice(0, space)] || [];
      const name = command.slice(space + 1);
      if (list && add) lists[list].set(name.toLowerCase(), name);
      else if (list) lists[list].delete(name.toLowerCase());
    }
    const everyone = byName([
      ...this.entries('usercache.json').map((entry) => entry.name),
      ...Object.values(lists).flatMap((list) => [...list.values()]),
      ...[...this.server.players.values()].map((player) => player.name),
    ]);
    const sorted = (map) => [...map.values()].sort((a, b) => a.localeCompare(b));
    return { whitelist: sorted(lists.whitelist), operators: sorted(lists.operators), banned: sorted(lists.banned), everyone: sorted(everyone) };
  }

  /** A player's skin as a data: URL, or null. Looked up once per run. */
  async head(name) {
    this.needInstalled();
    const key = String(name).toLowerCase();
    if (!this.heads.has(key)) {
      const entry = ['usercache.json', 'whitelist.json', 'ops.json', 'banned-players.json']
        .flatMap((file) => this.entries(file)).find((one) => one.name.toLowerCase() === key);
      const found = heads.find(String(name), entry?.uuid);
      this.heads.set(key, found);
      found.catch(() => this.heads.delete(key)); // asked again another time
    }
    return this.heads.get(key).catch(() => null);
  }

  // ---- starter kit ---------------------------------------------------------------------------------

  /** Asks Cubora what is in the starter kit. */
  async readKit() {
    this.needInstalled();
    if (this.server.state !== 'running' || this.store.data.features?.find((module) => module.id === 'kits')?.status === 'off') {
      this.kit = null;
    } else {
      const [line] = await this.server.ask(['kit json'], kit.isState, { idleMs: 50, firstMs: 5000 });
      this.kit = line ? kit.parse(line) : null;
    }
    this.changed();
  }

  /** One change to the starter kit. Resolves with Cubora's answer, or throws it when it was refused. */
  async changeKit(change, value, amount) {
    this.needInstalled();
    const command = kit.command(change, value, amount);
    if (this.server.state !== 'running') throw new UserError('Start the server first.');
    try {
      const [line] = await this.server.ask([command], kit.isAnswer, { idleMs: 50 });
      if (!line) throw new UserError('Cubora did not answer. The console may say why.');
      const { ok, text } = kit.answer(line);
      if (!ok) throw new UserError(text);
      return text;
    } finally {
      await this.readKit();
    }
  }

  // ---- settings that can be changed in other places too ---------------------------------------------

  /** Reads everything of the Features page again: Discord and the game change the same settings. */
  async readSettings() {
    this.needInstalled();
    if (this.server.state !== 'running') return;
    await this.readFeatures();
    await this.readDiscordSettings(null);
  }

  /** Asks Cubora for the settings of one Discord server of the bot; null is the one that was open, or the first. */
  async readDiscordSettings(id) {
    this.needInstalled();
    if (this.server.state !== 'running') return;
    const [line] = await this.server.ask(['settings discord json'], discordSettings.isAll, { idleMs: 50, firstMs: 5000 });
    const all = discordSettings.parseAll(line);
    if (all) {
      const wanted = all.servers.find((one) => one.id === (id || this.discordSettings?.open?.id)) || all.servers[0];
      const [one] = wanted ? await this.server.ask([`settings discord json ${wanted.id}`], discordSettings.isOne, { idleMs: 50, firstMs: 10_000 }) : [];
      all.open = discordSettings.parseOne(one);
    }
    this.discordSettings = all;
    this.changed();
  }

  /** Runs a console command that ends with "done" or "failed". Resolves with the answer, or throws it. */
  async askDiscord(command, firstMs = 10_000) {
    if (this.server.state !== 'running') throw new UserError('Start the server first.');
    const [line] = await this.server.ask([command], discordSettings.isAnswer, { idleMs: 50, firstMs });
    if (!line) throw new UserError('Cubora did not answer. The console may say why.');
    const { ok, text } = discordSettings.answer(line);
    if (!ok) throw new UserError(text);
    return text;
  }

  /** The questions of /setup, and what a build with these answers would do. */
  async readDiscordSetup(id, given) {
    this.needInstalled();
    const command = discordSettings.askSetup(id, given);
    if (this.server.state !== 'running') throw new UserError('Start the server first.');
    const [line] = await this.server.ask([command], discordSettings.isSetup, { idleMs: 50 });
    const setup = discordSettings.parseSetup(line);
    if (!setup) throw new UserError(discordSettings.isAnswer(line || '') ? discordSettings.answer(line).text : 'Cubora did not answer. It may be too old for this: look under Server settings, Updates.');
    return setup;
  }

  buildDiscord(id, given, old) {
    return this.askDiscord(discordSettings.build(id, given, old));
  }

  postOnDiscord(id, part, channel) {
    return this.askDiscord(discordSettings.post(id, part, channel));
  }

  /** Discord shows the address for friends. Said again after every start, because friends may have a new one by then. */
  async tellAddress() {
    const address = this.store.data.tunnel?.address;
    if (!address || !this.botOnline || this.server.state !== 'running' || !/^[\w.:-]+$/.test(address)) return;
    const phones = (this.bedrock().online && this.store.data.bedrockTunnel?.address) || '';
    const both = /^[\w.:-]+$/.test(phones) ? `${address} ${phones}` : address;
    if (this.toldAddress === both) return;
    this.toldAddress = both;
    await this.askDiscord(`settings discord address ${both}`).catch(() => {}); // an older Cubora does not know it
  }

  /** Changes one setting of a Discord server. Resolves with Cubora's answer, or throws it when it was refused. */
  async setOnDiscord(id, key, value) {
    this.needInstalled();
    const open = this.discordSettings?.open;
    const command = discordSettings.change(open?.id === id ? open : null, key, value);
    try {
      return await this.askDiscord(command);
    } finally {
      await this.readDiscordSettings(id);
    }
  }

  // ---- worlds --------------------------------------------------------------------------------------

  /** Time and weather, in one world of Cubora or, without an id, in the main one. */
  worldAction(action, id) {
    this.needInstalled();
    if (!Object.hasOwn(world.COMMANDS, action)) throw new UserError('Unknown action.');
    const one = id && worlds.find(this.store.data.worlds, id);
    if (id && !one) throw new UserError('Unknown world.');
    this.server.command(one && !one.main ? worlds.inside(one, world.COMMANDS[action]) : world.COMMANDS[action]);
  }

  /** The module that makes worlds is off on a server with one plain world, and then has no commands. */
  worldsAreOn() {
    return this.store.data.features?.find((module) => module.id === 'worlds')?.status === 'on';
  }

  /** Asks Cubora for its worlds. Leaves what is known alone when it does not answer. */
  async readWorlds() {
    this.needInstalled();
    if (this.server.state !== 'running') return;
    if (!this.worldsAreOn()) {
      if (this.store.data.worlds) this.store.set({ worlds: null });
      this.changed();
      return;
    }
    const fresh = worlds.parse(await this.server.ask(['worlds json'], worlds.isListLine, { firstMs: 5000 }));
    if (!fresh) return;
    this.store.set({ worlds: fresh });
    this.changed();
    // The lobby is built while players can already be on; look again until it stands.
    clearTimeout(this.lobbyTimer);
    if (fresh.lobby === 'building') this.lobbyTimer = setTimeout(() => this.readWorlds().catch(() => {}), LOBBY_LOOK).unref();
  }

  /** One "worlds ..." command. Resolves with Cubora's answer, or throws it when it was refused. */
  async askWorlds(command, firstMs = 20_000) {
    const [line] = await this.server.ask([command], worlds.isAnswer, { idleMs: 50, firstMs });
    if (!line) throw new UserError('Cubora did not answer. The console may say why.');
    const { ok, text } = worlds.answer(line);
    if (!ok) throw new UserError(text);
    return text;
  }

  /** Makes a world now, or at the next start when the server is off. The first one brings the lobby. */
  async createWorld(kind, name, twists, features, from = null) {
    this.needInstalled();
    // A world of one's own takes the place of an ordinary one that Cubora makes first.
    const wanted = worlds.check({ kind: from ? 'survival' : kind, name, twists, features });
    const taken = [...worlds.RESERVED, ...this.store.data.pendingWorlds.map((one) => one.id), ...(this.store.data.worlds?.list || []).map((one) => one.id)];
    if (taken.includes(wanted.id)) throw new UserError('There is already a world with this name. Choose another one.');
    if (from) await this.job('world', (options) => this.stageWorld(from, wanted.id, options('copy')));
    if (this.server.state === 'stopped') {
      this.store.set({ pendingWorlds: [...this.store.data.pendingWorlds, wanted] });
      this.changed();
      return 'The world is made at the next start.';
    }
    const made = await this.job('world', async () => {
      await this.switchWorldsOn();
      const text = await this.makeWorld(wanted);
      await this.readFeatures();
      await this.readWorlds();
      return text;
    });
    if (!from) return made;
    await this.restart(); // the map can only be put in while the server is off
    if (this.pendingImports().some((one) => one.id === wanted.id)) throw new UserError('The world was made, but your map is not in it yet. Restart the server to try again.');
    return 'Your world is in. The server started again to load it.';
  }

  /** Keeps a copy of the chosen world next to the server, until its place is ready. */
  async stageWorld(from, id, options) {
    const world = await ownWorld.inspect(from);
    this.checkWorldVersion(world.version, this.store.data.paper.version);
    const staged = path.join(this.store.data.root, 'imports', id);
    await fs.promises.rm(staged, { recursive: true, force: true });
    await ownWorld.copy(world.folder, path.join(staged, 'world'), options);
    this.store.set({ pendingImports: [...this.pendingImports().filter((one) => one.id !== id), { id, from: staged }] });
  }

  pendingImports() {
    return this.store.data.pendingImports || [];
  }

  checkWorldVersion(world, server) {
    if (world && paper.compareVersions(server, world) < 0) {
      throw new UserError(`This world was last played with Minecraft ${world}, and this server runs ${server}. A world can not go back to an older version.`);
    }
  }

  level() {
    return properties.read(this.file('server.properties'))['level-name'] || 'world';
  }

  /** Whether a brought world has its place now and only waits for the server to be off. */
  importsReady() {
    // After a failure it waits for a restart by hand, or the server would restart for ever.
    return !this.importFailed && this.pendingImports().some((one) => ownWorld.places(this.store.serverDir, this.level(), one.id));
  }

  /** While the server is off: puts brought worlds into the worlds that were made for them. */
  async applyImports() {
    for (const { id, from } of this.pendingImports()) {
      const aside = this.file('old-worlds', `replaced-${id}`);
      if (!(await ownWorld.swapIn(path.join(from, 'world'), this.store.serverDir, this.level(), id, aside))) continue;
      this.store.set({ pendingImports: this.pendingImports().filter((one) => one.id !== id) });
      await fs.promises.rm(from, { recursive: true, force: true });
      this.turns.touch();
    }
  }

  async switchWorldsOn() {
    if (this.worldsAreOn()) return;
    await this.server.ask(['settings set worlds.enabled on'], () => false, { firstMs: 1500 });
  }

  async makeWorld({ kind, id, name, twists, features }) {
    // A new world can take a minute on a slow computer.
    const text = await this.askWorlds(`worlds create ${kind} ${id} ${name}`, 180_000);
    // Checked again, because it may have waited in a file since it was chosen.
    const picked = worlds.check({ kind, name, twists: String(twists || '').split(',') }).twists;
    if (picked) await this.askWorlds(`worlds set ${id} twist ${picked}`);
    for (const feature of worlds.check({ kind, name, features }).features || []) {
      try {
        await this.askWorlds(`worlds set ${id} ${feature} on`);
      } catch (error) {
        if (this.server.state !== 'running') throw error;
        this.notice('warn', `In ${name}, ${categories.name(feature)} could not be switched on. ${error.message}`);
      }
    }
    return text;
  }

  dropWaitingWorld(id) {
    this.needInstalled();
    const staged = this.pendingImports().find((one) => one.id === id);
    // Once it is made, its map may still wait; only a world that was never made takes its copy with it.
    if (staged && !ownWorld.places(this.store.serverDir, this.level(), id)) {
      fs.rmSync(staged.from, { recursive: true, force: true });
      this.store.set({ pendingImports: this.pendingImports().filter((one) => one.id !== id) });
    }
    this.store.set({ pendingWorlds: this.store.data.pendingWorlds.filter((one) => one.id !== id) });
    this.changed();
  }

  /** Switches a feature or sets a rule in one world only. */
  async setInWorld(id, key, value) {
    this.needInstalled();
    const { text, command } = worlds.change(this.store.data.worlds, id, key, value);
    if (this.server.state !== 'running') throw new UserError('Start the server first.');
    try {
      return await this.askWorlds(command) || text;
    } finally {
      await this.readWorlds();
    }
  }

  async worldTask(task, id, name) {
    this.needInstalled();
    const one = worlds.find(this.store.data.worlds, id);
    if (!one || !['rename', 'remove', 'restore'].includes(task)) throw new UserError('Unknown world.');
    const text = await this.askWorlds(`worlds ${task} ${one.id}${task === 'rename' ? ` ${worlds.cleanName(name)}` : ''}`, 60_000);
    await this.readWorlds();
    return text;
  }

  /** Everyone starts from the beginning in one world, on a new map or on the same one. The old map stays on the disk. */
  async renewWorld(id, same) {
    this.needInstalled();
    const one = worlds.find(this.store.data.worlds, id);
    if (!one?.renew) throw new UserError('Unknown world.');
    return this.job('world', async () => {
      const text = await this.askWorlds(`worlds renew ${one.id} ${same ? 'same' : 'new'}`, 180_000);
      await this.readWorlds();
      return text;
    });
  }

  /** Switches off everything Cubora adds to one world. */
  async plainWorld(id) {
    this.needInstalled();
    const one = worlds.find(this.store.data.worlds, id);
    if (!one?.plain) throw new UserError('Unknown world.');
    const text = await this.askWorlds(`worlds plain ${one.id}`, 60_000);
    await this.readFeatures();
    await this.readWorlds();
    return text;
  }

  /** Puts a building from a file at the spawn of a world, or makes it the lobby. */
  async placeBuild(id, file) {
    this.needInstalled();
    const known = this.store.data.worlds;
    if (id === 'lobby' ? known?.lobby !== 'ready' : !worlds.find(known, id)?.build) throw new UserError('Unknown world.');
    const name = worlds.buildName(file);
    if (fs.statSync(file).size > MAX_BUILD) throw new UserError('This file is larger than 100 MB. Choose a smaller building.');
    return this.job('world', async () => {
      const folder = this.file('plugins', 'Cubora', 'builds');
      await fs.promises.mkdir(folder, { recursive: true });
      await fs.promises.copyFile(file, path.join(folder, name));
      const text = await this.askWorlds(`worlds build ${id} ${name}`, 600_000);
      await this.readWorlds();
      return text;
    });
  }

  /** The village as the lobby again. */
  async villageLobby() {
    this.needInstalled();
    const text = await this.askWorlds('worlds build lobby village');
    await this.readWorlds();
    return text;
  }

  /** A server with one plain world begins again at the next start. The old world moves to "old-worlds". */
  async startOver() {
    this.needInstalled();
    this.needOff();
    if (this.store.data.worlds) throw new UserError('Start the server and choose the world that should start over.');
    if (!this.hasWorld()) throw new UserError('There is no world yet. It is made at the next start.');
    return this.job('world', async () => {
      const main = properties.read(this.file('server.properties'))['level-name'] || 'world';
      let folder = this.file('old-worlds', new Date().toISOString().slice(0, 10));
      for (let n = 2; fs.existsSync(folder); n += 1) folder = this.file('old-worlds', `${new Date().toISOString().slice(0, 10)}-${n}`);
      await fs.promises.mkdir(folder, { recursive: true });
      const moved = [];
      try {
        for (const name of [main, `${main}_nether`, `${main}_the_end`]) {
          if (!fs.existsSync(this.file(name))) continue;
          await fs.promises.rename(this.file(name), path.join(folder, path.basename(name)));
          moved.push(name);
        }
      } catch (error) {
        // All of it or nothing: half an old world would be mixed with a new one.
        for (const name of moved) await fs.promises.rename(path.join(folder, path.basename(name)), this.file(name));
        throw error;
      }
      this.writeProperties({ 'level-seed': '' });
      this.turns.touch();
      return `A new world is made at the next start. The old one is in the folder old-worlds/${path.basename(folder)}.`;
    });
  }

  /** Asks the running server how its game rule switches stand. */
  async readWorld() {
    this.needInstalled();
    if (this.server.state !== 'running') return;
    const { version } = this.store.data.paper;
    const entries = world.rulesFor(version).map(([id, rule]) => [id, rule, world.ruleName(rule, version)]);
    const lines = await this.server.ask(entries.map(([, , name]) => `gamerule ${name}`), (text) => world.ANSWER.test(text));
    const values = Object.fromEntries(lines.map((line) => world.ANSWER.exec(line).slice(1)));
    for (const [id, rule, name] of entries) {
      if (name in values) this.rules[id] = (values[name] === 'true') !== rule.reversed;
    }
    this.changed();
  }

  async setRule(id, on) {
    this.needInstalled();
    if (!world.rulesFor(this.store.data.paper.version).some(([one]) => one === id)) throw new UserError('Unknown setting.');
    const rule = world.RULES[id];
    this.server.command(`gamerule ${world.ruleName(rule, this.store.data.paper.version)} ${Boolean(on) !== rule.reversed}`);
    if (id === 'alwaysDay' && on) this.server.command(world.COMMANDS.noon);
    if (id === 'sameWeather' && on) this.server.command(world.COMMANDS.clear);
    await this.readWorld();
  }

  /** Runs one long job at a time and shows its progress. */
  async job(name, work) {
    if (this.busy) throw new UserError('Wait until the current task is finished.');
    this.busy = name;
    this.abort = new AbortController();
    this.changed();
    try {
      return await work((step) => ({
        signal: this.abort.signal,
        onProgress: (done, total) => this.emit('progress', { step, done, total }),
      }));
    } finally {
      this.busy = null;
      this.abort = null;
      this.emit('progress', null);
      this.changed();
    }
  }

  cancel() {
    this.abort?.abort();
  }

  needOff() {
    if (this.server.state !== 'stopped') throw new UserError('Stop the server first.');
  }

  needInstalled() {
    if (!this.store.data.installed) throw new UserError('Set up the server first.');
  }

  // ---- setup ---------------------------------------------------------------------------------------

  /** Checks what the setup asked for, before anything is written. */
  plan({ root, version, name, worlds: wanted, features: chosen, games, memoryMb, maxPlayers, difficulty, whitelist, owner, eula, from, setup, moderation, closeMain, noLobby, mainName, language, onlineMode, passwordLogin, bedrock: phones, world, rules }) {
    if (eula !== true) throw new UserError('Minecraft servers can only run once you agree to the Minecraft EULA.');
    if (typeof root !== 'string' || !path.isAbsolute(root)) throw new UserError('Choose a folder for the server.');
    const player = String(owner || '').trim();
    if (player && !PLAYER.test(player)) throw new UserError('That is not a Minecraft name.');
    const label = cleanLabel(name) || 'Minecraft server';
    // A server that is brought in keeps its own settings.
    const theirs = setup && !from ? setups.check(setup) : null;
    const settings = from ? {} : this.checkSettings({ ...theirs?.server, motd: label, 'max-players': maxPlayers, difficulty, 'white-list': whitelist });
    if (!from) Object.assign(settings, { 'enforce-whitelist': settings['white-list'], 'server-port': '25565' });
    if (!from && onlineMode === false) settings['online-mode'] = 'false';
    if (world && (from || !path.isAbsolute(String(world)))) throw new UserError('Choose the folder of your world.');
    const pendingWorlds = worlds.checkAll(wanted || []);
    const extras = [...(chosen || []), ...(games ? ['arenas'] : []), ...(moderation === true ? MODERATION : [])];
    const pendingSettings = Object.fromEntries(categories.withNeeds(extras).map((id) => [`${id}.enabled`, 'on']));
    // What the bot does is on from the start, so "no moderation" has to switch its part off.
    if (moderation === false) for (const id of BOT_MODERATION) pendingSettings[`${id}.enabled`] = 'off';
    const pending = theirs ? setups.toPending(theirs) : { pendingWorlds, pendingSettings, pendingInWorlds: [], pendingGames: Boolean(games) };
    if (!theirs && !from && /^[a-z]{2,3}(_[a-z]{2,4})?$/.test(language || '') && language !== 'en') {
      Object.assign(pending.pendingSettings, { 'language.enabled': 'on', 'language.default': language });
    }
    // Password login only makes sense where Minecraft does not check accounts itself.
    if (settings['online-mode'] === 'false' && passwordLogin === true) pending.pendingSettings['login.enabled'] = 'on';
    // First the switch, then what it does.
    if (!from && !theirs && rules) {
      const { keepInventory, nether, end, unlocks } = rules;
      Object.assign(pending.pendingSettings, { 'mainrules.enabled': 'on' });
      if (typeof keepInventory === 'boolean') pending.pendingSettings['mainrules.keep-inventory'] = keepInventory ? 'on' : 'off';
      if (nether === false) pending.pendingSettings['mainrules.nether'] = 'off';
      if (end === false) pending.pendingSettings['mainrules.end'] = 'off';
      if (unlocks === true) pending.pendingSettings['unlocks.enabled'] = 'on';
    }
    // Whoever makes the server is shown as its owner where ranks are on.
    if (player) pending.pendingSettings['groups.owner'] = player;
    // Without Survival the first world is closed, once there is another world to arrive in.
    pending.pendingCloseMain = !theirs && !from && closeMain === true && pendingWorlds.length > 0;
    pending.pendingNoLobby = pending.pendingCloseMain && noLobby === true && pendingWorlds.length === 1 && !pending.pendingGames;
    pending.pendingMainName = !theirs && !from && !pending.pendingCloseMain && pendingWorlds.length && String(mainName || '').trim() ? worlds.cleanName(mainName) : null;
    if (from && version && !/^\d+(\.\d+)+$/.test(version)) throw new UserError('Choose a Minecraft version.');
    return {
      root, version, from: from || null, name: label, settings, memoryMb: this.checkMemory(memoryMb), ...pending,
      owner: player || null, bedrock: phones === true && !from, world: world || null,
      pendingCommands: player ? [`whitelist add ${player}`, `op ${player}`] : [],
    };
  }

  /** Downloads and places everything. `ours` is true when this goes on with an attempt that was interrupted. */
  async install(plan, { bot, ours }) {
    const { root, version, from, settings } = plan;
    await this.job('install', async (options) => {
      const serverDir = path.join(root, 'server');
      if (!ours && fs.existsSync(serverDir) && fs.readdirSync(serverDir).length) {
        throw new UserError(`${serverDir} already has files in it. Choose another folder.`);
      }
      const found = from ? await importing.inspect(from) : null;
      if (found) importing.checkTarget(from, root);
      if (found?.version && paper.compareVersions(version, found.version) < 0) {
        throw new UserError(`This server was last used with Minecraft ${found.version}. Its worlds can not go back to an older version.`);
      }
      try {
        await fs.promises.mkdir(path.join(serverDir, 'plugins'), { recursive: true });
      } catch (error) {
        throw new UserError('The launcher may not write to this folder. Choose another one.', { cause: error });
      }
      this.store.set({ root, from, name: plan.name });
      const own = plan.world ? await ownWorld.inspect(plan.world) : null;
      if (own) this.checkWorldVersion(own.version, version);
      if (found) await importing.copy(from, serverDir, options('copy'));
      if (own) await ownWorld.copy(own.folder, path.join(serverDir, 'world'), options('copy'));
      const minimum = await paper.javaMinimum(version);
      const javaPath = await ensureJava(minimum, path.join(this.dataDir, 'java'), options('java'));
      const installed = await this.installPaper(version, options('paper'), serverDir);
      this.emit('progress', { step: 'plugin', done: 0, total: 0 });
      const plugin = await this.placeBundledPlugin();
      // The address and port a hosting provider gave do not exist on this computer.
      properties.write(this.file('server.properties'), found ? { 'server-ip': '', 'server-port': '25565' } : settings);
      await this.acceptEula();
      if (bot) this.keepToken(bot);
      this.store.set({
        installed: true, paper: installed, plugin, javaPath, memoryMb: plan.memoryMb, owner: plan.owner,
        // Cubora's own choices stay when the server already had it.
        pendingProfile: found?.hasCubora ? null : VANILLA,
        pendingSettings: plan.pendingSettings, pendingWorlds: plan.pendingWorlds, pendingInWorlds: plan.pendingInWorlds, pendingCommands: plan.pendingCommands, pendingGames: plan.pendingGames, pendingCloseMain: plan.pendingCloseMain, pendingNoLobby: plan.pendingNoLobby, pendingMainName: plan.pendingMainName,
      });
      if (plan.bedrock) {
        // The server is installed either way; phones can be switched on later on the Home page.
        try {
          const files = await bedrock.fetchAll(version, this.bedrockFolder(), options('addon'));
          this.store.set({ pendingBedrock: { on: true, files } });
          await this.applyBedrock();
        } catch (error) {
          if (options('addon').signal.aborted) return;
          this.complain(new UserError(`The server is installed, but phones and consoles are not switched on yet. ${error.message}`));
        }
      }
    });
  }

  /** Paper from the launcher's own store of downloads, which all servers share. */
  installPaper(version, options, serverDir = this.store.serverDir) {
    return paper.installPaper(version, serverDir, { ...options, cache: path.join(this.dataDir, 'cache', 'paper') });
  }

  acceptEula() {
    return fs.promises.writeFile(this.file('eula.txt'), '# Accepted by the owner in the Cubora Launcher. https://aka.ms/MinecraftEULA\neula=true\n');
  }

  async placeBundledPlugin() {
    if (!fs.existsSync(this.bundledPlugin)) {
      throw new UserError('This launcher was built without the Cubora plugin. Run "npm run plugin" first, or use a finished download.');
    }
    await this.putPlugin(this.bundledPlugin);
    return { version: this.version, sha256: await sha256(this.bundledPlugin) };
  }

  async putPlugin(source) {
    const target = this.file('plugins', 'cubora.jar');
    await fs.promises.mkdir(path.dirname(target), { recursive: true });
    await fs.promises.copyFile(source, `${target}.new`);
    await fs.promises.rename(`${target}.new`, target);
    // Two Cuboras would get in each other's way.
    await fs.promises.rm(this.file(oldName.JAR), { force: true });
    this.turns.touch();
  }

  // ---- running -------------------------------------------------------------------------------------

  async start({ update = true, takeOver = false } = {}) {
    this.needInstalled();
    this.needOff();
    const { data } = this.store;
    await this.turns.quiet();
    await this.job('start', async (options) => {
      await sounds.dropLive(this.store.serverDir); // said live once, not for those who join next time
      const port = this.port();
      const other = this.portUser(port);
      if (other) throw new UserError(`${other} is already on, and both use port ${port}. Stop it first, or give one of them another port under Server settings.`);
      if (!(await portIsFree(port))) {
        throw new UserError(`Something else already uses port ${port}, most likely another Minecraft server. Close it, or choose another port under Server settings.`);
      }
      await this.turns.begin(options, { takeOver });
      try {
        await this.launch(update, options);
      } catch (error) {
        await this.turns.release();
        throw error;
      }
    });
  }

  async launch(update, options) {
    const { data } = this.store;
    if (update && data.autoUpdate) await this.autoUpdate(options);
    // Both are quick when nothing is missing, and repair the server when something was deleted.
    const javaPath = await ensureJava(this.store.data.paper.javaMinimum, path.join(this.dataDir, 'java'), options('java'));
    if (javaPath !== data.javaPath) this.store.set({ javaPath });
    if (!fs.existsSync(this.file(data.paper.jar))) this.store.set({ paper: await this.installPaper(data.paper.version, options('paper')) });
    if (!fs.existsSync(this.file('plugins', 'cubora.jar')) || fs.existsSync(this.file(oldName.JAR))) this.store.set({ plugin: await this.placeBundledPlugin() });
    if (data.dailyBackup && this.hasWorld()) {
      const last = backups.list(this.store.backupDir).find((one) => one.kind === 'automatic');
      if (!last || Date.now() - last.created > DAY) {
        this.emit('progress', { step: 'backup', done: 0, total: 0 });
        // A failed backup is worth a warning, not a server that stays off.
        await this.makeBackup('automatic').catch((error) => this.complain(error));
      }
    }
    await this.applyImports().then(() => { this.importFailed = false; }, (error) => { this.importFailed = true; this.complain(error); });
    await this.applyBedrock().catch((error) => this.complain(error)); // the others can still play
    this.borrowBedrock();
    const env = { ...process.env };
    delete env.CUBORA_TOKEN;
    const token = this.token();
    if (token) env.CUBORA_TOKEN = token;
    this.server.start({ java: javaPath, args: [...storeFlags(), ...this.arguments()], cwd: this.store.serverDir, env });
    this.turns.touch();
    this.turns.watch();
  }

  arguments() {
    const { paper: installed, memoryMb } = this.store.data;
    return [
      `-Xms${Math.min(1024, memoryMb)}M`, `-Xmx${memoryMb}M`, ...paper.safeFlags(installed.flags),
      '-Dfile.encoding=UTF-8', '-Dstdout.encoding=UTF-8', '-Dstderr.encoding=UTF-8', '-Dterminal.jline=false', '-Dterminal.ansi=false',
      '-jar', installed.jar, '--nogui',
    ];
  }

  stop() {
    return this.server.stop();
  }

  async restart() {
    this.restarting = true; // so that a shared server is not given back in between
    try {
      await this.server.stop();
      await this.start();
    } catch (error) {
      this.handBack();
      throw error;
    } finally {
      this.restarting = false;
    }
  }

  async afterStart() {
    const { data } = this.store;
    const { pendingProfile, pendingSettings, pendingCommands } = data;
    if (pendingProfile) {
      // The first line only shows the plan; Cubora applies what it showed last.
      await this.server.ask([`profiles apply ${pendingProfile}`, `profiles apply ${pendingProfile} confirm`], () => false, { firstMs: 3000 });
      this.store.set({ pendingProfile: null });
    }
    for (const command of pendingCommands) this.server.command(command);
    const keys = Object.keys(pendingSettings);
    if (keys.length) await this.server.ask(keys.map((key) => `settings set ${key} ${pendingSettings[key]}`), () => false, { firstMs: 1000 });
    this.store.set({ pendingSettings: {}, pendingCommands: [] });
    await this.makeWaitingWorlds();
    await this.setUpWorlds();
    await this.readFeatures();
    await this.readWorlds();
    const missed = keys.filter((key) => {
      const target = features.find(this.store.data.features, key);
      if (!target) return false;
      const now = target.setting ? target.setting.value : target.module.status === 'off' ? 'off' : 'on';
      return now !== pendingSettings[key];
    });
    if (missed.length) this.notice('warn', `Cubora did not accept: ${missed.join(', ')}. The console says why.`);
  }

  /** How long until players can join, from the last time or else a guess. */
  guessStart() {
    const { startMs, features: known, pendingWorlds, pendingGames } = this.store.data;
    this.plainStart = Boolean(known) && !pendingWorlds.length && !pendingGames;
    return (startMs || (known ? START_MS : FIRST_START_MS)) + (pendingWorlds.length + (pendingGames ? 1 : 0)) * WORLD_MS;
  }

  /**
   * Paper says "Done" while Cubora may still turn players away. So the server counts as ready when Cubora says so and
   * the launcher's own work after the start is done. An older Cubora says nothing; then a short wait has to do.
   */
  async waitForReady() {
    if (this.server.state === 'running' && !this.busy && this.importsReady()) {
      this.notice('ok', 'The server starts once more, to load your world.');
      await this.restart().catch((error) => this.complain(error));
      return;
    }
    const { startedAt } = this.server;
    const same = () => this.server.state === 'running' && this.server.startedAt === startedAt;
    if (!same()) return;
    if (!this.saidReady) {
      await new Promise((resolve) => {
        const timer = setTimeout(finish, this.readyWait ?? (this.store.data.plugin?.version === this.version ? READY_WAIT.ours : READY_WAIT.other));
        const server = this;
        function finish() {
          clearTimeout(timer);
          server.off('said-ready', finish);
          server.server.off('exit', finish);
          resolve();
        }
        this.once('said-ready', finish);
        this.server.once('exit', finish);
      });
    }
    if (!same()) return;
    this.ready = true;
    // What Paper unpacked and patched for this version saves the next server that work.
    paper.keepPrepared(this.store.serverDir, path.join(this.dataDir, 'cache', 'paper'), this.store.data.paper.jar).catch(() => {});
    // One that made worlds or waited for the line in vain says nothing about the next start.
    if (this.plainStart && this.saidReady) this.store.set({ startMs: Date.now() - startedAt });
    this.notice('ok', 'The server is ready. Players can join now.');
    this.emit('ready');
    this.changed();
  }

  /** One after the other. What fails is told and not tried again; what a stop interrupted is. */
  async makeWaitingWorlds() {
    const { pendingWorlds, pendingGames, pendingCloseMain } = this.store.data;
    if (!pendingWorlds.length && !pendingGames && !pendingCloseMain) return;
    await this.job('world', async () => {
      await this.switchWorldsOn();
      // Without the lobby the first extra world builds none, so players join straight into it.
      if (this.store.data.pendingNoLobby) await this.server.ask(['settings set worlds.lobby off'], () => false, { firstMs: 1500 });
      while (this.store.data.pendingWorlds.length) {
        const [wanted] = this.store.data.pendingWorlds;
        this.emit('progress', { step: 'world', name: wanted.name, done: 0, total: 0 });
        const said = this.saidReady;
        try {
          this.saidReady = false; // Cubora shuts its door for this, and says again when it is open
          await this.makeWorld(wanted);
        } catch (error) {
          this.saidReady ||= said;
          if (this.server.state !== 'running') return;
          this.notice('warn', `The world ${wanted.name} was not made. ${error.message}`);
        }
        this.dropWaitingWorld(wanted.id);
      }
      if (this.store.data.pendingGames && !(await this.addGames())) return;
      if (this.store.data.pendingCloseMain && !(await this.closeMainWorld())) return;
      if (this.store.data.pendingMainName) {
        await this.askWorlds(`worlds rename ${worlds.RESERVED[0]} ${this.store.data.pendingMainName}`).catch((error) => this.notice('warn', error.message));
        if (this.server.state !== 'running') return;
        this.store.set({ pendingMainName: null });
      }
      if (this.store.data.pendingNoLobby) {
        // Worlds that are added later get a lobby again.
        await this.server.ask(['settings set worlds.lobby on'], () => false, { firstMs: 1500 });
        this.store.set({ pendingNoLobby: false });
        this.notice('ok', 'Your world is ready. Players join straight into it.');
        return;
      }
      this.notice('ok', 'Your worlds are ready. Players arrive in the lobby and choose where to go.');
    });
  }

  /** What a shared setup says about single worlds. Only what differs is typed. */
  async setUpWorlds() {
    if (!this.store.data.pendingInWorlds.length || this.store.data.pendingWorlds.length) return;
    await this.readFeatures();
    await this.readWorlds();
    const known = this.store.data.worlds;
    let refused = 0;
    for (const { id, set } of known ? this.store.data.pendingInWorlds : []) {
      const one = worlds.find(known, id);
      for (const [key, wanted] of Object.entries(one ? set : {})) {
        const feature = one.features.find((each) => each.id === key);
        const now = feature ? (feature.on ? 'on' : 'off') : one.rules.find((each) => each.id === key)?.value;
        if (String(now) === wanted || feature?.locked) continue;
        try {
          await this.askWorlds(worlds.change(known, id, key, wanted).command);
        } catch {
          if (this.server.state !== 'running') return;
          refused++;
        }
      }
    }
    await this.readWorlds();
    this.store.set({ pendingInWorlds: [] });
    if (refused) this.notice('warn', `${refused} settings of single worlds could not be taken over. Look at the Worlds page.`);
  }

  /** Takes the first world out of the lobby, for a server set up without Survival. False when the server stopped meanwhile. */
  async closeMainWorld() {
    await this.askWorlds(`worlds remove ${worlds.RESERVED[0]}`).catch((error) => this.notice('warn', `Survival is still open. ${error.message}`));
    if (this.server.state !== 'running') return false;
    this.store.set({ pendingCloseMain: false });
    return true;
  }

  /** Minigame arenas belong to the lobby, so that has to stand first. False when the server stopped meanwhile. */
  async addGames() {
    this.emit('progress', { step: 'world', name: 'Lobby', done: 0, total: 0 });
    if (this.store.data.worlds?.lobby !== 'ready') this.saidReady = false;
    await this.askWorlds('worlds create lobby').catch((error) => this.notice('warn', error.message));
    await this.readFeatures();
    for (const end = Date.now() + 5 * 60_000; Date.now() < end; await new Promise((resolve) => { setTimeout(resolve, 3000); })) {
      if (this.server.state !== 'running') return false;
      await this.readWorlds();
      if (this.store.data.worlds?.lobby !== 'ready') continue;
      this.server.command('hub games');
      this.store.set({ pendingGames: false });
      return true;
    }
    this.notice('warn', 'The lobby took too long, so it has no minigames yet. They are tried again at the next start.');
    return true;
  }

  afterExit({ code, expected, uptimeMs, ready }) {
    if (expected) {
      if (!this.restarting) this.handBack();
      this.changed();
      return;
    }
    if (this.quitting) return;
    if (!ready) {
      this.turns.release();
      this.notice('error', this.explain() || `The server closed while it was starting (code ${code}). The last lines of the console say why.`);
      return;
    }
    const now = Date.now();
    this.crashes = this.crashes.filter((at) => now - at < 15 * 60_000).concat(now);
    if (this.store.data.restartAfterCrash && this.crashes.length < MAX_CRASHES) {
      this.notice('warn', `The server stopped by itself after ${Math.max(1, Math.round(uptimeMs / 60_000))} min. It is being started again.`);
      this.start({ update: false }).catch((error) => { this.complain(error); this.handBack(); });
    } else {
      this.notice('error', 'The server stopped by itself and stays off. The last lines of the console say why.');
      this.handBack();
    }
  }

  /** The usual reasons a server does not come up, in words that help. */
  explain() {
    const text = this.server.lines.slice(-200).join('\n');
    if (/OutOfMemoryError|Could not reserve enough space|insufficient memory/i.test(text)) return 'The computer does not have that much free memory. Give the server less, or close other programs.';
    if (/FAILED TO BIND TO PORT|Address already in use/i.test(text)) return 'Another program already uses the port of this server. Close it, or choose another port.';
    if (/DirectoryLock|already locked|session\.lock/i.test(text)) return 'This world is already open in another server. Close that one first.';
    if (/UnknownHostException|Failed to download/i.test(text)) return 'Paper could not download its files. Check your internet connection and start again.';
    if (/No space left on device|not enough space on the disk/i.test(text)) return 'The disk is full. Free some space and start again.';
    return null;
  }

  command(line) {
    this.server.command(line);
  }

  // ---- the buttons of the phone --------------------------------------------------------------------

  /** Types commands and tells what the server said to them, as a short text. The console shows it too. */
  async say(commands) {
    if (this.server.state !== 'running') throw new UserError('Start the server first.');
    const heard = new Set();
    const hear = (line) => {
      const text = CONSOLE_ANSWER.exec(line)?.[1];
      if (text && heard.size < 2) heard.add(text);
    };
    this.server.on('line', hear);
    try {
      for (const command of commands) this.server.command(command);
      await new Promise((resolve) => { setTimeout(resolve, ANSWER_MS); });
    } finally {
      this.server.off('line', hear);
    }
    return [...heard].join(' · ') || 'Done.';
  }

  deck() {
    return this.store.data.deck || deck.DEFAULTS;
  }

  saveDeck(buttons) {
    this.needInstalled();
    this.store.set({ deck: buttons === null ? null : deck.check(buttons) });
    this.changed();
  }

  /** Does what a button says, one step after the other. Stops at the first one that fails. */
  async pressButton(id) {
    this.needInstalled();
    const button = this.deck().find((one) => one.id === id);
    if (!button) throw new UserError('This button is not there any more.');
    let answer = 'Done.';
    for (const { do: kind, value } of deck.check([button])[0].steps) {
      if (kind === 'wait') await new Promise((resolve) => { setTimeout(resolve, value * 1000); });
      else if (kind === 'sky') this.worldAction(value);
      else if (kind === 'server') await { start: () => this.start(), stop: () => this.stop(), restart: () => this.restart(), backup: () => this.backup() }[value]();
      else answer = await this.say(deck.COMMANDS[kind](value));
    }
    return answer;
  }

  toPlayer(action, name, other) {
    this.needInstalled();
    return this.say(deck.toPlayer(action, name, other));
  }

  /** A round of Manhunt with one runner drawn by chance, from whoever is in its world or on the list. */
  manhunt(on) {
    this.needInstalled();
    return this.say([on ? 'manhunt start random 1' : 'manhunt stop']);
  }

  // ---- phones and consoles -------------------------------------------------------------------------

  bedrock() {
    if (!this.store.data.installed) return { on: false, online: false, port: bedrock.PORT, mediaPort: bedrock.MEDIA_PORT };
    const now = bedrock.state(this.store.serverDir, this.store.data.paper.version);
    return { ...now, online: now.online && !this.store.data.bedrockStale };
  }

  bedrockOnline() {
    return bedrock.online(this.store.serverDir);
  }

  /**
   * One switch: the two programs, their settings and Cubora's part. Switching off keeps every file and setting. A server
   * that is on holds its plugins, so then the download is done now and the rest at the next start.
   */
  async setBedrock(on) {
    this.needInstalled();
    if (on === this.bedrock().on) { // taken back before the restart
      if (this.store.data.pendingBedrock) this.store.set({ pendingBedrock: null });
      this.changed();
      return;
    }
    if (!on) {
      if (this.server.state === 'stopped') await this.bedrockOff();
      else this.store.set({ pendingBedrock: { on: false } });
      this.changed();
      return;
    }
    this.bedrockComing = true;
    try {
      await this.job('bedrock', async (options) => {
        const files = await bedrock.fetchAll(this.store.data.paper.version, this.bedrockFolder(), options('addon'));
        this.store.set({ pendingBedrock: { on: true, files } });
        if (this.server.state === 'stopped') await this.applyBedrock();
      });
    } finally {
      this.bedrockComing = false;
      if (!this.store.data.pendingBedrock) await fs.promises.rm(this.bedrockFolder(), { recursive: true, force: true });
      this.changed();
    }
  }

  bedrockFolder() {
    return path.join(this.dataDir, 'download', `bedrock-${this.id}`);
  }

  async bedrockOff() {
    const version = this.store.data.paper.version;
    for (const one of plugins.list(this.pluginDir(), version)) {
      if (one.on && bedrock.NAMES.includes(one.name)) await plugins.setOn(this.pluginDir(), version, one.file, false);
    }
    this.turns.touch();
  }

  /** Does what was waiting, while the server is off. */
  async applyBedrock() {
    const { pendingBedrock } = this.store.data;
    if (!pendingBedrock) return;
    this.store.set({ pendingBedrock: null }); // what fails is told once
    if (!pendingBedrock.on) {
      await this.bedrockOff();
      return;
    }
    if (!pendingBedrock.files.every((file) => fs.existsSync(file))) throw new UserError('The programs for phones and consoles are gone. Switch it on again.');
    // All of them are here. Plugins that are on already, like an own ViaVersion, are replaced.
    for (const file of pendingBedrock.files) await plugins.add(this.pluginDir(), file, { minecraft: this.store.data.paper.version, running: false });
    await fs.promises.rm(this.bedrockFolder(), { recursive: true, force: true });
    if (!bedrock.state(this.store.serverDir, this.store.data.paper.version).online) bedrock.configure(this.store.serverDir);
    // Without this, players from Bedrock can not chat.
    this.writeProperties({ 'enforce-secure-profile': 'false' });
    // Cubora takes it at the next start, like every change made while the server is off.
    const { features: known, pendingSettings } = this.store.data;
    if (!known || features.find(known, 'bedrock.enabled')) this.store.set({ pendingSettings: { ...pendingSettings, 'bedrock.enabled': 'on' } });
    this.borrowBedrock();
    this.turns.touch();
  }

  /** Takes over what was copied from playit.gg for another server here, because they share the address. */
  borrowBedrock() {
    if (!this.store.data.installed || !this.bedrock().on || this.bedrock().online) return;
    const from = this.bedrockSettings();
    if (!from) return;
    bedrock.configure(this.store.serverDir, from.settings);
    this.store.set({ bedrockStale: false, bedrockTunnel: { ...from.tunnel } });
    this.changed();
  }

  /** The text copied from playit.gg, which opens the server to Bedrock players from everywhere. Geyser reads it when it starts. */
  connectBedrock(text) {
    this.needInstalled();
    if (!this.bedrock().on) throw new UserError('Let phones and consoles join first.');
    bedrock.configure(this.store.serverDir, bedrock.parsePasted(text));
    this.store.set({ bedrockStale: false });
    this.bedrockRestart = this.server.state !== 'stopped';
    this.turns.touch();
    this.emit('bedrock');
    this.changed();
  }

  // ---- players -------------------------------------------------------------------------------------

  player(action, name) {
    this.needInstalled();
    const commands = {
      kick: `kick ${name}`, ban: `ban ${name}`, pardon: `pardon ${name}`, op: `op ${name}`, deop: `deop ${name}`,
      allow: `whitelist add ${name}`, disallow: `whitelist remove ${name}`,
    };
    if (!Object.hasOwn(commands, action)) throw new UserError('Unknown action.');
    if (!PLAYER.test(name)) throw new UserError('That is not a Minecraft name.');
    // A Bedrock player who was never here is unknown to Minecraft; Floodgate looks the name up.
    if (name.startsWith('.') && ['allow', 'disallow'].includes(action)) commands[action] = `fwhitelist ${action === 'allow' ? 'add' : 'remove'} ${name.slice(1)}`;
    if (this.server.state === 'running') {
      this.server.command(commands[action]);
      setTimeout(() => this.changed(), 1500).unref(); // the server writes its lists a moment later
      return 'Done.';
    }
    if (action === 'kick') throw new UserError('The server is off.');
    this.store.set({ pendingCommands: [...this.store.data.pendingCommands.filter((one) => one !== commands[action]), commands[action]] });
    this.changed();
    return 'This happens at the next start.';
  }

  /** A code with which one player chooses a new password. Kept out of the console view; it works once, for an hour. */
  async passwordCode(name) {
    this.needInstalled();
    if (!PLAYER.test(name)) throw new UserError('That is not a Minecraft name.');
    if (this.server.state !== 'running') throw new UserError('Start the server first.');
    const [line] = await this.server.ask([`password code ${name}`], (text) => LOGIN_ANSWER.test(text), { idleMs: 50, firstMs: 5000 });
    const [, code, problem] = LOGIN_ANSWER.exec(line || '') || [];
    if (!code) throw new UserError(problem || 'Cubora did not answer. Is password login switched on?');
    return code;
  }

  /** Switches password login. Also before the first start, when Cubora has not said yet what it can do. */
  async setPasswordLogin(on) {
    this.needInstalled();
    const key = 'login.enabled';
    if (this.store.data.features) {
      if (!features.find(this.store.data.features, key)) throw new UserError('The Cubora of this server is too old for password login. Update it on the Updates page and start the server once.');
      return this.setFeature(key, on);
    }
    this.store.set({ pendingSettings: { ...this.store.data.pendingSettings, [key]: on ? 'on' : 'off' } });
    this.changed();
    return { ok: true, text: 'Saved. It applies at the next start.' };
  }

  // ---- settings ------------------------------------------------------------------------------------

  checkSettings(changes) {
    const out = {};
    for (const [key, raw] of Object.entries(changes)) {
      if (raw === undefined) continue;
      if (!Object.hasOwn(SERVER_SETTINGS, key)) throw new UserError('Unknown setting.');
      const rule = SERVER_SETTINGS[key];
      if (rule.type === 'switch') out[key] = raw === true || raw === 'true' ? 'true' : 'false';
      else if (rule.type === 'choice') {
        if (!rule.options.includes(raw)) throw new UserError(`Choose one of: ${rule.options.join(', ')}.`);
        out[key] = raw;
      } else if (rule.type === 'number') {
        const number = Number(raw);
        if (raw === '' || !Number.isInteger(number) || number < rule.min || number > rule.max) throw new UserError(`Enter a whole number from ${rule.min} to ${rule.max}.`);
        out[key] = String(number);
      } else out[key] = String(raw).replace(/[\u0000-\u001f\u007f]/g, ' ').trim().slice(0, rule.max);
    }
    return out;
  }

  checkMemory(raw) {
    const { min, max } = memoryLimits();
    const value = Number(raw);
    if (!Number.isInteger(value) || value < min || value > max) throw new UserError(`Choose between ${min / GB} and ${max / GB} GB of memory.`);
    return value;
  }

  /** Saves server.properties and what the launcher keeps itself. Minecraft reads its file at the start only. */
  saveSettings({ memoryMb, restartAfterCrash, dailyBackup, autoUpdate, ...changes }) {
    this.needInstalled();
    const checked = this.checkSettings(changes);
    const own = {};
    if (memoryMb !== undefined) own.memoryMb = this.checkMemory(memoryMb);
    if (restartAfterCrash !== undefined) own.restartAfterCrash = Boolean(restartAfterCrash);
    if (dailyBackup !== undefined) own.dailyBackup = Boolean(dailyBackup);
    if (autoUpdate !== undefined) own.autoUpdate = Boolean(autoUpdate);
    if ('white-list' in checked) checked['enforce-whitelist'] = checked['white-list'];
    if ('motd' in checked) own.name = cleanLabel(checked.motd) || this.store.data.name;
    const { owner } = this.store.data;
    const mode = properties.read(this.file('server.properties'))['online-mode'] || 'true';
    if (owner && 'online-mode' in checked && checked['online-mode'] !== mode && this.people().operators.some((one) => one.toLowerCase() === owner.toLowerCase())) {
      const again = [`whitelist add ${owner}`, `op ${owner}`];
      own.pendingCommands = [...this.store.data.pendingCommands.filter((one) => !again.includes(one)), ...again];
    }
    if (Object.keys(checked).length) this.writeProperties(checked);
    this.store.set(own);
    if (this.server.state === 'running') {
      if ('white-list' in checked) this.server.command(`whitelist ${checked['white-list'] === 'true' ? 'on' : 'off'}`);
      // These two can change at once; the rest is read at the next start.
      if ('difficulty' in checked) this.server.command(`difficulty ${checked.difficulty}`);
      if ('gamemode' in checked) this.server.command(`defaultgamemode ${checked.gamemode}`);
    }
    this.changed();
  }

  async readFeatures(id) {
    const lines = await this.server.ask([id ? `settings list ${id}` : 'settings list'], features.isListLine);
    const fresh = features.parse(lines);
    if (!fresh.length) return;
    this.store.set({ features: id ? features.merge(this.store.data.features, fresh) : fresh });
    this.changed();
  }

  /** Normal, Lifesteal or Hardcore for a server with one world. The one that goes is switched off first. */
  async setSurvivalType(type) {
    this.needInstalled();
    const wanted = { normal: null, lifesteal: 'hearts', hardcore: 'hardcore' };
    if (!Object.hasOwn(wanted, type)) throw new UserError('Unknown setting.');
    const changes = ['hearts', 'hardcore'].filter((id) => features.find(this.store.data.features, `${id}.enabled`))
      .map((id) => [`${id}.enabled`, id === wanted[type] ? 'on' : 'off'])
      .sort(([, a], [, b]) => a.localeCompare(b)); // "off" before "on"
    if (this.server.state !== 'running') {
      const rest = Object.entries(this.store.data.pendingSettings).filter(([key]) => !changes.some(([one]) => one === key));
      this.store.set({ pendingSettings: Object.fromEntries([...rest, ...changes]) });
      this.changed();
      return;
    }
    await this.server.ask(changes.map(([key, value]) => `settings set ${key} ${value}`), () => false, { firstMs: 1500 });
    await this.readFeatures();
  }

  /** "All on" and "All off": many switches in one go, with what they need first. */
  async setFeatures(ids, on) {
    this.needInstalled();
    const known = (id) => features.find(this.store.data.features, `${id}.enabled`);
    // Logging in and phones are decisions of their own, which change who can join.
    const asked = ids.filter((id) => !['login', 'bedrock'].includes(id) && known(id));
    const list = (on ? categories.withNeeds(asked).filter(known) : asked);
    if (!list.length) return;
    const value = on ? 'on' : 'off';
    if (this.server.state !== 'running') {
      this.store.set({ pendingSettings: { ...this.store.data.pendingSettings, ...Object.fromEntries(list.map((id) => [`${id}.enabled`, value])) } });
      this.changed();
      return;
    }
    await this.server.ask(list.map((id) => `settings set ${id}.enabled ${value}`), () => false, { firstMs: 1500 });
    await this.readFeatures();
  }

  /** Changes a module switch or setting of Cubora: now when the server is on, otherwise at its next start. */
  async setFeature(key, raw) {
    this.needInstalled();
    const target = features.find(this.store.data.features, key);
    if (!target) throw new UserError('Unknown setting.');
    const { value, error } = features.check(target, raw);
    if (error) throw new UserError(error);
    if (this.server.state !== 'running') {
      this.store.set({ pendingSettings: { ...this.store.data.pendingSettings, [key]: value } });
      this.changed();
      return { ok: true, text: 'Saved. It applies at the next start.' };
    }
    if (value === '') {
      this.server.command(`settings reset ${key}`);
      await this.readFeatures(target.module.id);
      return { ok: true, text: 'Back to the default.' };
    }
    let answer = '';
    const lines = await this.server.ask([`settings set ${key} ${value}`, `settings list ${target.module.id}`], (text) => {
      if (features.isListLine(text)) return true;
      if (!text.startsWith('[') && !answer) answer = text;
      return false;
    });
    this.store.set({ features: features.merge(this.store.data.features, features.parse(lines)) });
    this.changed();
    const now = features.find(this.store.data.features, key);
    const effective = now.setting ? now.setting.value : now.module.status === 'off' ? 'off' : 'on';
    return { ok: effective === value, text: answer || (effective === value ? 'Saved.' : 'Cubora did not accept this.') };
  }

  // ---- Discord -------------------------------------------------------------------------------------

  token() {
    const { token } = this.store.data;
    if (!token) return null;
    try {
      return this.reveal(token);
    } catch {
      this.notice('warn', 'The saved bot token can not be read any more. Enter it again on the Discord page.');
      return null;
    }
  }

  keepToken({ token, bot }) {
    this.store.set({ token: this.protect(token), bot });
  }

  async connectBot(token) {
    const result = await discord.check(token);
    this.keepToken(result);
    this.changed();
    return { bot: result.bot, missing: result.missing, restart: this.server.state !== 'stopped' };
  }

  async checkBot() {
    const token = this.token();
    if (!token) throw new UserError('Connect the bot first.');
    const { bot, missing } = await discord.check(token);
    return { bot, missing };
  }

  savedToken() {
    const token = this.token();
    if (!token) throw new UserError('Connect the bot first.');
    return token;
  }

  botServers() {
    return discord.servers(this.savedToken());
  }

  botChannels(server) {
    return discord.channels(this.savedToken(), server);
  }

  sendBotTest(channel) {
    return discord.sendTest(this.savedToken(), channel);
  }

  writeAsBot(channel, text) {
    return discord.write(this.savedToken(), channel, text);
  }

  botProfile() {
    return discord.profile(this.savedToken());
  }

  /** The user saw the test message on Discord. */
  botTestArrived() {
    if (!this.store.data.bot) return;
    this.store.set({ bot: { ...this.store.data.bot, tested: true } });
    this.changed();
  }

  async saveBotProfile(changes) {
    const { name } = await discord.saveProfile(this.savedToken(), changes);
    this.store.set({ bot: { ...this.store.data.bot, name } });
    this.changed();
  }

  forgetBot() {
    this.store.set({ token: null, bot: null });
    this.changed();
  }

  invite(smaller) {
    return discord.inviteUrl(this.store.data.bot?.id, smaller);
  }

  // ---- backups -------------------------------------------------------------------------------------

  makeBackup(kind) {
    const { paper: installed, plugin } = this.store.data;
    return backups.create(this.store.serverDir, this.store.backupDir, {
      kind, paper: installed.version, plugin, live: this.server.state !== 'stopped',
    });
  }

  async backup() {
    this.needInstalled();
    if (['starting', 'stopping'].includes(this.server.state)) throw new UserError('Wait until the server has started or stopped.');
    await this.job('backup', async () => {
      const live = this.server.state === 'running';
      if (live) await this.saveOff();
      try {
        await this.makeBackup('manual');
      } finally {
        if (live) this.saveOn();
      }
    });
  }

  /** Writes the world out and keeps its files still, so that they can be copied. */
  async saveOff() {
    const saved = await this.server.ask(['save-off', 'save-all flush'], (text) => text.startsWith('Saved the game'), { idleMs: 300, firstMs: 60_000 });
    if (saved.length) return;
    this.saveOn();
    throw new UserError('The server did not finish saving its world, so it was not copied. Stop the server and try again.');
  }

  saveOn() {
    if (this.server.state === 'running') this.server.command('save-on');
  }

  // ---- sharing and moving --------------------------------------------------------------------------

  /** The setup alone, for someone who wants the same server from the start. */
  setup() {
    this.needInstalled();
    const names = plugins.list(this.pluginDir(), this.store.data.paper.version).filter((one) => !one.cubora).map((one) => one.name);
    return setups.make(this.store.data, properties.read(this.file('server.properties')), names);
  }

  /** The whole server as one file, for another computer or a hosting provider. */
  async saveMoveFile(target) {
    this.needInstalled();
    this.needOff();
    return this.job('pack', (options) => archive.pack(this.store.serverDir, target, options('pack')));
  }

  /** From now on friends run this server in turns, through this place. */
  async share(place, me) {
    this.needInstalled();
    if (['starting', 'stopping'].includes(this.server.state)) throw new UserError('Wait until the server has started or stopped.');
    const live = this.server.state === 'running';
    await this.job('share', async (options) => {
      if (live) await this.saveOff();
      try {
        await this.turns.create(place, me, options, { live });
      } finally {
        if (live) this.saveOn();
      }
    });
    if (live && this.server.state === 'stopped') await this.handBack(); // stopped while the world was on its way
  }

  /** After a stop. Waits for what else is being done; the launcher closes only when this is through. */
  handBack(tries = 0) {
    clearTimeout(this.retry);
    this.handing = this.giveBack().catch((error) => {
      if (!this.store.data.shared?.nonce) return;
      if (!tries) this.complain(new UserError(`The world is not saved for your friends yet. ${error.message} The launcher tries again by itself while it is open.`));
      this.handBackLater(tries);
    });
    return this.handing;
  }

  handBackLater(tries = 0) {
    clearTimeout(this.retry);
    if (this.quitting) return;
    this.retry = setTimeout(() => this.handBack(tries + 1), Math.min(2 ** tries, 10) * 60_000);
    this.retry.unref();
  }

  /** After the launcher or the computer was ended in the middle of a turn: the world goes to the friends now. */
  async recoverShared() {
    if (!this.store.data.shared?.nonce || this.server.state !== 'stopped') return;
    this.cutOff = true;
    if (await this.outlived()) {
      this.turns.problem = OUTLIVED;
      this.changed();
      this.retry = setTimeout(() => this.recoverShared(), 60_000);
      this.retry.unref();
      return;
    }
    await this.handBack();
  }

  /** The game can go on when the launcher is ended by force. Its world must not be copied while it is written. */
  async outlived() {
    if (this.cutOff && await portIsFree(this.port())) this.cutOff = false;
    return Boolean(this.cutOff);
  }

  /** Two versions of the world: takes the friend's. Mine stays beside the server. */
  async useTheirs() {
    this.needInstalled();
    this.needOff();
    await this.job('fetch', async (options) => {
      await this.turns.begin(options, { keepTheirs: true });
      await this.turns.release();
    });
  }

  async giveBack() {
    if (!this.store.data.shared?.nonce) return;
    while (this.busy) await new Promise((resolve) => { setTimeout(resolve, 200); });
    if (this.server.state !== 'stopped') return; // started again meanwhile
    if (await this.job('share', (options) => this.turns.finish(options))) this.notice('ok', 'Saved for your friends. The next one can start the server now.');
  }

  /** Shares the world as it is here now: between two stops, after a problem, or in place of a friend's. */
  async shareNow() {
    this.needInstalled();
    if (['starting', 'stopping'].includes(this.server.state)) throw new UserError('Wait until the server has started or stopped.');
    if (await this.outlived()) throw new UserError(OUTLIVED);
    return this.job('share', async (options) => {
      const live = this.server.state === 'running';
      if (!live) await this.turns.begin(options, { keepMine: true });
      else await this.saveOff();
      try {
        return await this.turns.finish(options, { live });
      } catch (error) {
        if (live) this.saveOn();
        else if (this.store.data.shared?.nonce) this.handBackLater();
        throw error;
      }
    });
  }

  /** The world as it was before the last friend's turn was fetched. */
  lastTurnDir() {
    return path.join(this.store.backupDir, 'last-turn');
  }

  /** Puts a packed server in place of this one. What was here stays beside it: for good when nobody else has it (`keep`), otherwise until the next time. */
  async takeArchive(file, world, options, { keep }) {
    const { data } = this.store;
    let installed = data.paper;
    if (installed?.version !== world.minecraft) {
      const javaPath = await ensureJava(await paper.javaMinimum(world.minecraft), path.join(this.dataDir, 'java'), options('java'));
      installed = await this.installPaper(world.minecraft, options('paper'));
      this.store.set({ javaPath });
    }
    const aside = await backups.swapIn(this.store.serverDir, (fresh) => archive.unpack(file, fresh, options('unpack')));
    await this.acceptEula();
    this.store.set({ paper: installed, plugin: world.plugin });
    if (keep) this.notice('warn', `You had changes that were not shared. They are kept in ${aside}`);
    else {
      try {
        await fs.promises.rm(this.lastTurnDir(), { recursive: true, force: true });
        await fs.promises.mkdir(this.store.backupDir, { recursive: true });
        if ((await fs.promises.readdir(aside)).length) await fs.promises.rename(aside, this.lastTurnDir());
        else await fs.promises.rmdir(aside);
      } catch { /* then it stays under its longer name */ }
    }
  }

  /** Joins a server that a friend shared, with the state its place has now. `ours` as in install(). */
  async join(plan, { place, me, state, ours }) {
    await this.job('install', async (options) => {
      const serverDir = path.join(plan.root, 'server');
      if (!ours && fs.existsSync(serverDir) && fs.readdirSync(serverDir).length) throw new UserError(`${serverDir} already has files in it. Choose another folder.`);
      try {
        await fs.promises.mkdir(serverDir, { recursive: true });
      } catch (error) {
        throw new UserError('The launcher may not write to this folder. Choose another one.', { cause: error });
      }
      this.store.set({ root: plan.root, from: plan.from, name: plan.name, memoryMb: plan.memoryMb, shared: { place, me, turn: 0, nonce: null, changed: false } });
      await this.turns.fetch(this.turns.place(), state, options);
      this.store.set({ installed: true });
    });
  }

  async restoreBackup(id) {
    this.needInstalled();
    this.needOff();
    const chosen = backups.list(this.store.backupDir).find((one) => one.id === id);
    if (!chosen) throw new UserError('Unknown backup.');
    return this.job('restore', async (options) => {
      // Fetched first: without it the old world would have no server to run on.
      const { data } = this.store;
      const before = data.paper.version;
      const installed = chosen.paper === before ? data.paper : await this.installPaper(chosen.paper, options('paper'));
      const aside = await backups.restore(this.store.serverDir, this.store.backupDir, id);
      this.store.set({ paper: installed, plugin: chosen.plugin || data.plugin });
      this.turns.touch();
      // Otherwise the next start would undo going back.
      if (data.autoUpdate && paper.compareVersions(installed.version, before) < 0) {
        this.store.set({ autoUpdate: false });
        this.notice('warn', 'Updating Minecraft by itself is now off, so this older version stays.');
      }
      return aside;
    });
  }

  async deleteBackup(id) {
    this.needInstalled();
    await backups.remove(this.store.backupDir, id);
    this.changed();
  }

  // ---- plugins -------------------------------------------------------------------------------------

  pluginDir() {
    return this.file('plugins');
  }

  plugins() {
    this.needInstalled();
    return plugins.list(this.pluginDir(), this.store.data.paper.version);
  }

  /** Files the user chose or dropped on the window. Each one that fails says why; the others are still added. */
  async addPlugins(files) {
    this.needInstalled();
    if (['starting', 'stopping'].includes(this.server.state)) throw new UserError('Wait until the server has started or stopped.');
    return this.job('plugin', () => this.placePlugins(files));
  }

  async placePlugins(files) {
    const added = [];
    for (const file of files) {
      try {
        const one = await plugins.add(this.pluginDir(), String(file), { minecraft: this.store.data.paper.version, running: this.server.state !== 'stopped' });
        added.push(one.name);
        if (one.warning) this.notice('warn', one.warning);
      } catch (error) {
        this.complain(error);
      }
    }
    this.turns.touch();
    return added;
  }

  async removePlugin(file) {
    this.needInstalled();
    this.needOff();
    await plugins.remove(this.pluginDir(), this.store.data.paper.version, file);
    this.turns.touch();
  }

  async togglePlugin(file, on) {
    this.needInstalled();
    this.needOff();
    await plugins.setOn(this.pluginDir(), this.store.data.paper.version, file, on === true);
    this.turns.touch();
  }

  searchPlugins(text) {
    this.needInstalled();
    return modrinth.search(text, this.store.data.paper.version);
  }

  /** From Modrinth, together with the plugins it can not run without. What is installed already is left alone. */
  async installPlugin(id) {
    this.needInstalled();
    if (['starting', 'stopping'].includes(this.server.state)) throw new UserError('Wait until the server has started or stopped.');
    return this.job('plugin', async (options) => {
      const folder = path.join(this.dataDir, 'download', `plugins-${this.id}`);
      try {
        const version = this.store.data.paper.version;
        const files = await modrinth.fetchPlugin(String(id), version, folder, options('addon'));
        const there = new Set(plugins.list(this.pluginDir(), version).map((one) => one.name.toLowerCase()));
        const wanted = files.filter((file, i) => i === files.length - 1 || !there.has(plugins.inspect(file).name.toLowerCase()));
        return await this.placePlugins(wanted);
      } finally {
        await fs.promises.rm(folder, { recursive: true, force: true });
      }
    });
  }

  // ---- resource pack -------------------------------------------------------------------------------

  /** Players' games download the pack from this address when they join. */
  async setResourcePack(text, required) {
    this.needInstalled();
    const url = resourcePack.address(text);
    await this.job('resourcepack', async (options) => {
      const sha1 = await resourcePack.check(url, path.join(this.dataDir, 'download'), options('addon'));
      // Without an id of its own Minecraft makes one from the address, so an old one has to go.
      const old = 'resource-pack-id' in properties.read(this.file('server.properties')) ? { 'resource-pack-id': '' } : {};
      this.writeProperties({ 'resource-pack': url, 'resource-pack-sha1': sha1, 'require-resource-pack': String(required === true), ...old });
    });
  }

  requireResourcePack(required) {
    this.needInstalled();
    this.writeProperties({ 'require-resource-pack': String(required === true) });
    this.changed();
  }

  removeResourcePack() {
    this.needInstalled();
    this.writeProperties({ 'resource-pack': '', 'resource-pack-sha1': '', 'require-resource-pack': 'false' });
    this.changed();
  }

  // ---- own sounds ----------------------------------------------------------------------------------

  /** Whether the running server still hands out the recordings from before the last change. */
  soundsWait() {
    return this.server.state === 'running' && this.soundsGiven !== sounds.stamp(this.store.serverDir);
  }

  soundsModule() {
    return this.store.data.features?.find((module) => module.id === 'sounds');
  }

  /** Keeps a recording. The first one also switches the feature on. */
  async keepSound(id, samples, voice) {
    this.needInstalled();
    const { name } = sounds.find(id);
    if (this.store.data.features && !this.soundsModule()) throw new UserError('The Cubora of this server is too old for own sounds. Update it under Server settings, Updates and start the server once.');
    await sounds.add(this.store.serverDir, id, samples, voice);
    this.turns.touch();
    if (!this.store.data.features) this.store.set({ pendingSettings: { ...this.store.data.pendingSettings, 'sounds.enabled': 'on' } });
    else if (this.soundsModule().status === 'off') {
      await this.setFeature('sounds.enabled', true);
      // A feature that starts reads the pack and gives it to everyone.
      if (this.server.state === 'running') this.soundsGiven = sounds.stamp(this.store.serverDir);
    }
    this.changed();
    return `${name}: kept.`;
  }

  async removeTake(file) {
    this.needInstalled();
    await sounds.remove(this.store.serverDir, file);
    this.turns.touch();
    this.changed();
  }

  readTake(file) {
    this.needInstalled();
    return fs.promises.readFile(sounds.takeFile(this.store.serverDir, file));
  }

  /** Lets the running server read the pack again and send it to everyone who is on. */
  async giveSounds() {
    this.needInstalled();
    if (this.server.state !== 'running') throw new UserError('Start the server first.');
    const now = sounds.stamp(this.store.serverDir);
    const [line] = await this.server.ask(['sounds reload'], sounds.isAnswer, { idleMs: 50 });
    if (!line) throw new UserError('Cubora did not answer. The console may say why.');
    const { ok, text } = sounds.answer(line);
    if (!ok) throw new UserError(`The sounds could not be sent: ${text}`);
    this.soundsGiven = now;
    this.changed();
    return 'Sent. Players hear them in a moment.';
  }

  /** Something said into the microphone, heard by everyone at once: their game loads it, then plays it. */
  async sayLive(samples) {
    this.needInstalled();
    if (this.server.state !== 'running') throw new UserError('Start the server first.');
    if (!this.server.players.size) throw new UserError('Nobody is on the server to hear it.');
    const module = this.soundsModule();
    if (!module) throw new UserError('The Cubora of this server is too old for own sounds. Update it under Server settings, Updates and start the server once.');
    if (module.status === 'off') await this.setFeature('sounds.enabled', true);
    await sounds.setLive(this.store.serverDir, samples);
    const now = sounds.stamp(this.store.serverDir);
    const [line] = await this.server.ask(['sounds live'], sounds.isAnswer, { idleMs: 50 });
    if (!line) throw new UserError('Cubora did not answer. Update it under Server settings, Updates, then restart the server.');
    const { ok, text } = sounds.answer(line);
    if (!ok) throw new UserError(`The sounds could not be sent: ${text}`);
    this.soundsGiven = now;
    this.changed();
    const heard = Number(text) || 0;
    if (!heard) throw new UserError('Nobody heard it. Players have to say Yes to the sounds of this server, and be in a world that has them.');
    return `Sent to ${heard} ${heard === 1 ? 'player' : 'players'}. It plays once their game has loaded it.`;
  }

  playForAll(id) {
    this.needInstalled();
    this.server.command(`execute as @a at @s run playsound minecraft:${sounds.find(id).events[0]} master @s`);
  }

  // ---- how it runs ---------------------------------------------------------------------------------

  /** Memory, processor and tick speed of a running server, or null. */
  async stats() {
    const pid = this.server.pid;
    if (this.server.state !== 'running' || !pid) return null;
    const used = await stats.usage(pid);
    const before = this.lastUsage?.pid === pid ? this.lastUsage : null;
    const now = used && { ...used, pid, at: Date.now() };
    this.lastUsage = now;
    let tps = null;
    if (this.server.state === 'running') {
      const [line] = await this.server.ask(['tps'], (text) => stats.TPS.test(text), { idleMs: 50, firstMs: 3000 });
      if (line) tps = Math.min(20, Number(stats.TPS.exec(line)[1]));
    }
    return { memory: used?.memory ?? null, processor: before && now ? stats.processor(before, now) : null, tps };
  }

  /** What each world of a running server holds, or null. */
  async worldLoad() {
    if (this.server.state !== 'running') return null;
    return load.parse(await this.server.ask(['cubora load'], load.isLoadLine, { idleMs: 100, firstMs: 3000 }));
  }

  /** What someone who works on the server or on Cubora wants to see. */
  developerInfo() {
    this.needInstalled();
    const { data } = this.store;
    return {
      Minecraft: data.paper.version,
      'Paper build': String(data.paper.build),
      'Cubora plugin': `${data.plugin.version} (sha256 ${data.plugin.sha256.slice(0, 12)})`,
      Launcher: this.version,
      Java: data.javaPath ? report.javaVersion(data.javaPath) || 'unknown' : 'not downloaded yet',
      'Java needed': String(data.paper.javaMinimum),
      'Java file': data.javaPath || 'not downloaded yet',
      'Java arguments': this.arguments().join(' '),
      'Process id': this.server.pid ? String(this.server.pid) : 'the server is off',
      Port: String(this.port()),
      System: `${os.type()} ${os.release()} ${process.arch}, ${os.availableParallelism()} processor threads, ${Math.round(os.totalmem() / 1024 ** 3)} GB memory`,
      Folder: this.store.serverDir,
    };
  }

  /** The text for someone who helps with a problem, with everything private taken out. */
  report() {
    const info = this.developerInfo();
    delete info['Java arguments'];
    delete info['Process id'];
    const { data } = this.store;
    let installed = [];
    try {
      installed = this.plugins().map((one) => `${one.name} ${one.version || ''}${one.on ? '' : ' (off)'}`);
    } catch { /* a report without the list still helps */ }
    const secrets = [this.token(), data.tunnel?.address, data.bedrockTunnel?.address,
      properties.read(this.file('server.properties'))['rcon.password']];
    const lines = this.server.lines.length ? this.server.lines : report.lastLog(this.store.serverDir);
    return report.build({ info, plugins: installed, features: (data.features || []).filter((one) => one.status !== 'off').map((one) => one.id), lines, secrets });
  }

  // ---- updates -------------------------------------------------------------------------------------

  async checkUpdates() {
    this.needInstalled();
    const { data } = this.store;
    const [build, versions, release] = await Promise.all([paper.latestBuild(data.paper.version), paper.listVersions(), releases.latest()]);
    const newerRelease = release && releases.compare(release.version, data.plugin.version) > 0;
    this.updates = {
      checkedAt: Date.now(),
      build: build.id > data.paper.build ? build.id : null,
      minecraft: versions.versions.filter((version) => paper.compareVersions(version, data.paper.version) > 0),
      early: versions.early,
      recommended: versions.recommended,
      plugin: newerRelease && release.jar ? release.version
        : releases.compare(this.version, data.plugin.version) > 0 ? this.version : null,
      launcher: release && releases.compare(release.version, this.version) > 0 ? { version: release.version, page: release.page } : null,
    };
    this.changed();
  }

  /** Newest Paper for the same or a newer Minecraft. A backup comes first, because worlds can't go back. */
  async updatePaper(version) {
    this.needInstalled();
    this.needOff();
    const { data } = this.store;
    if (paper.compareVersions(version, data.paper.version) < 0) throw new UserError('A world can not go back to an older Minecraft. Restore a backup instead.');
    await this.job('update', (options) => this.installVersion(version, options));
    await this.checkUpdates();
  }

  /** A backup first, then the newest Paper of that Minecraft version. */
  async installVersion(version, options) {
    await this.backupBeforeUpdate();
    const old = this.store.data.paper.jar;
    const minimum = await paper.javaMinimum(version);
    const javaPath = await ensureJava(minimum, path.join(this.dataDir, 'java'), options('java'));
    const installed = await this.installPaper(version, options('paper'));
    this.store.set({ paper: installed, javaPath });
    if (old !== installed.jar) await fs.promises.rm(this.file(old), { force: true });
    this.turns.touch();
  }

  /**
   * Moves to the newest Minecraft that has a finished Paper, as part of a start. A problem (no internet, no room for
   * the backup) is told and the server starts as it was.
   */
  async autoUpdate(options) {
    const before = this.store.data.paper.version;
    try {
      const { recommended } = await paper.listVersions();
      if (this.abort.signal.aborted) throw new UserError('Cancelled.');
      if (paper.compareVersions(recommended, before) <= 0) return;
      await this.installVersion(recommended, options);
      this.updates = null;
      this.notice('ok', `Updated to Minecraft ${recommended}. Everyone needs that version to join now.`);
    } catch (error) {
      if (this.abort.signal.aborted) throw error;
      this.notice('warn', `Minecraft was not updated, the server starts with ${before}. ${error.message}`);
    }
  }

  async updatePlugin() {
    this.needInstalled();
    this.needOff();
    await this.job('update', async (options) => {
      const release = await releases.latest();
      const { plugin } = this.store.data;
      const online = release?.jar && releases.compare(release.version, plugin.version) > 0 && releases.compare(release.version, this.version) >= 0;
      if (!online && releases.compare(this.version, plugin.version) <= 0) throw new UserError('Cubora is up to date.');
      await this.backupBeforeUpdate();
      if (!online) {
        this.store.set({ plugin: await this.placeBundledPlugin() });
        return;
      }
      const file = path.join(this.dataDir, 'download', `${this.id}.jar`);
      await download(release.jar.url, file, { sha256: release.jar.sha256, size: release.jar.size, ...options('plugin') });
      await this.putPlugin(file);
      await fs.promises.rm(file, { force: true });
      this.store.set({ plugin: { version: release.version, sha256: release.jar.sha256 } });
    });
    await this.checkUpdates();
  }

  async backupBeforeUpdate() {
    if (!this.hasWorld()) return;
    this.emit('progress', { step: 'backup', done: 0, total: 0 });
    await this.makeBackup('before update');
  }
}

module.exports = { GameServer, SERVER_SETTINGS, lanAddresses, memoryLimits };
