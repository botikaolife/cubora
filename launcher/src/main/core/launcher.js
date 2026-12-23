'use strict';

const { EventEmitter } = require('node:events');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const backups = require('./backups');
const discord = require('./discord');
const features = require('./features');
const heads = require('./heads');
const hosts = require('./hosts');
const paper = require('./paper');
const properties = require('./properties');
const releases = require('./releases');
const styles = require('./styles');
const world = require('./world');
const { ensureJava } = require('./java');
const { UserError, download, sha256 } = require('./net');
const { Server, portIsFree } = require('./server');
const { Store } = require('./store');

const DAY = 24 * 60 * 60 * 1000;
const GB = 1024;
const PLAYER = /^\.?[A-Za-z0-9_]{1,17}$/;
const MAX_CRASHES = 3;

// What each command does to the lists. Used to show what waits for the next start.
const LIST_CHANGES = {
  'whitelist add': ['whitelist', true], 'whitelist remove': ['whitelist', false],
  op: ['operators', true], deop: ['operators', false], ban: ['banned', true], pardon: ['banned', false],
};

/** The settings of server.properties the launcher shows. Everything else in that file is left alone. */
const SERVER_SETTINGS = {
  motd: { type: 'text', max: 120 },
  'max-players': { type: 'number', min: 1, max: 500 },
  difficulty: { type: 'choice', options: ['peaceful', 'easy', 'normal', 'hard'] },
  gamemode: { type: 'choice', options: ['survival', 'creative', 'adventure'] },
  'white-list': { type: 'switch' },
  'view-distance': { type: 'number', min: 3, max: 32 },
  'simulation-distance': { type: 'number', min: 3, max: 32 },
  'server-port': { type: 'number', min: 1024, max: 65535 },
};

function memoryLimits() {
  const total = Math.floor(os.totalmem() / 1024 / 1024);
  const max = Math.max(2 * GB, Math.floor((total - 2 * GB) / 512) * 512);
  const suggested = Math.min(max, total >= 12 * GB ? 4 * GB : total >= 7 * GB ? 3 * GB : 2 * GB);
  return { total, min: GB, max, suggested };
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
 * Everything the app does, without any window. Emits "state" (something to redraw), "line" (console), "progress"
 * ({ step, done, total } or null) and "notice" ({ kind: ok|warn|error, text }).
 */
class Launcher extends EventEmitter {
  /**
   * @param {{ dataDir: string, version: string, bundledPlugin: string, protect: (text: string) => string,
   *   reveal: (text: string) => string }} options
   */
  constructor({ dataDir, version, bundledPlugin, protect, reveal }) {
    super();
    this.dataDir = dataDir;
    this.version = version;
    this.bundledPlugin = bundledPlugin;
    this.protect = protect;
    this.reveal = reveal;
    this.store = new Store(path.join(dataDir, 'launcher.json'));
    this.server = new Server();
    this.busy = null;
    this.crashes = [];
    this.updates = null;
    this.rules = {}; // game rule switches, as the running server last said
    this.heads = new Map();
    this.server.on('state', (state) => {
      if (state !== 'running') this.rules = {};
      this.changed();
    });
    this.server.on('players', () => this.changed());
    this.server.on('line', (line) => this.emit('line', line));
    this.server.on('state', (state) => {
      if (state === 'running') this.afterStart().catch((error) => this.complain(error));
    });
    this.server.on('exit', (result) => this.afterExit(result));
  }

  // ---- what the window sees ------------------------------------------------------------------------

  changed() {
    this.emit('state', this.snapshot());
  }

  notice(kind, text) {
    this.emit('notice', { kind, text });
  }

  complain(error) {
    this.notice('error', error instanceof UserError ? error.message : `Something went wrong: ${error.message}`);
  }

  snapshot() {
    const { data } = this.store;
    const state = {
      version: this.version,
      platform: process.platform,
      installed: data.installed,
      root: data.root,
      suggestedRoot: path.join(os.homedir(), 'Cubora'),
      memory: { ...memoryLimits(), value: data.memoryMb },
      styles,
      hosts,
      busy: this.busy,
      server: {
        state: this.server.state,
        stuck: this.server.stuck,
        startedAt: this.server.startedAt,
        players: [...this.server.players.values()],
      },
      updates: this.updates,
    };
    if (!data.installed) return state;
    const values = properties.read(this.file('server.properties'));
    return {
      ...state,
      paper: { version: data.paper.version, build: data.paper.build },
      plugin: data.plugin,
      settings: Object.fromEntries(Object.keys(SERVER_SETTINGS).filter((key) => key in values).map((key) => [key, values[key]])),
      limits: SERVER_SETTINGS,
      restartAfterCrash: data.restartAfterCrash,
      dailyBackup: data.dailyBackup,
      bot: data.bot,
      features: data.features,
      waiting: Object.keys(data.pendingSettings).length + data.pendingCommands.length + (data.pendingProfile ? 1 : 0),
      waitingSettings: data.pendingSettings,
      waitingProfile: data.pendingProfile,
      ...this.people(),
      rules: this.rules,
      addresses: { port: Number(values['server-port']) || 25565, lan: lanAddresses() },
      backups: backups.list(this.store.backupDir),
    };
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
    const entry = ['usercache.json', 'whitelist.json', 'ops.json', 'banned-players.json']
      .flatMap((file) => this.entries(file)).find((one) => one.name.toLowerCase() === key);
    if (!entry?.uuid) return null;
    if (!this.heads.has(entry.uuid)) {
      const found = heads.skin(entry.uuid);
      this.heads.set(entry.uuid, found);
      found.catch(() => this.heads.delete(entry.uuid)); // asked again another time
    }
    return this.heads.get(entry.uuid).catch(() => null);
  }

  // ---- the world -----------------------------------------------------------------------------------

  worldAction(action) {
    this.needInstalled();
    if (!Object.hasOwn(world.COMMANDS, action)) throw new UserError('Unknown action.');
    this.server.command(world.COMMANDS[action]);
  }

  /** Asks the running server how its game rule switches stand. */
  async readWorld() {
    this.needInstalled();
    if (this.server.state !== 'running') return;
    const { version } = this.store.data.paper;
    const entries = Object.entries(world.RULES).map(([id, rule]) => [id, rule, world.ruleName(rule, version)]);
    const lines = await this.server.ask(entries.map(([, , name]) => `gamerule ${name}`), (text) => world.ANSWER.test(text));
    const values = Object.fromEntries(lines.map((line) => world.ANSWER.exec(line).slice(1)));
    for (const [id, rule, name] of entries) {
      if (name in values) this.rules[id] = (values[name] === 'true') !== rule.reversed;
    }
    this.changed();
  }

  async setRule(id, on) {
    this.needInstalled();
    if (!Object.hasOwn(world.RULES, id)) throw new UserError('Unknown setting.');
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

  versions() {
    return paper.listVersions();
  }

  async install({ root, version, style, memoryMb, motd, maxPlayers, difficulty, whitelist, owner, eula, token }) {
    if (this.store.data.installed) throw new UserError('The server is already set up.');
    if (eula !== true) throw new UserError('Minecraft servers can only run once you agree to the Minecraft EULA.');
    if (typeof root !== 'string' || !path.isAbsolute(root)) throw new UserError('Choose a folder for the server.');
    if (style && !styles.some((one) => one.id === style)) throw new UserError('Choose one of the server styles.');
    const player = String(owner || '').trim();
    if (player && !PLAYER.test(player)) throw new UserError('That is not a Minecraft name.');
    const settings = this.checkSettings({ motd, 'max-players': maxPlayers, difficulty, 'white-list': whitelist });
    const memory = this.checkMemory(memoryMb);

    await this.job('install', async (options) => {
      const bot = token ? await discord.check(token) : null;
      const serverDir = path.join(root, 'server');
      const ours = this.store.data.root === root; // an attempt that was interrupted goes on where it was
      if (!ours && fs.existsSync(serverDir) && fs.readdirSync(serverDir).length) {
        throw new UserError(`${serverDir} already has files in it. Choose another folder.`);
      }
      try {
        await fs.promises.mkdir(path.join(serverDir, 'plugins'), { recursive: true });
      } catch (error) {
        throw new UserError('The launcher may not write to this folder. Choose another one.', { cause: error });
      }
      this.store.set({ root });
      const minimum = await paper.javaMinimum(version);
      const javaPath = await ensureJava(minimum, path.join(this.dataDir, 'java'), options('java'));
      const installed = await paper.installPaper(version, serverDir, options('paper'));
      this.emit('progress', { step: 'plugin', done: 0, total: 0 });
      const plugin = await this.placeBundledPlugin();
      properties.write(this.file('server.properties'), { ...settings, 'enforce-whitelist': settings['white-list'], 'server-port': '25565' });
      await fs.promises.writeFile(this.file('eula.txt'), '# Accepted by the owner in the Cubora Launcher. https://aka.ms/MinecraftEULA\neula=true\n');
      const pendingCommands = player ? [`whitelist add ${player}`, `op ${player}`] : [];
      if (bot) this.keepToken(bot);
      this.store.set({ installed: true, paper: installed, plugin, javaPath, memoryMb: memory, pendingProfile: style || null, pendingCommands });
    });
  }

  async placeBundledPlugin() {
    if (!fs.existsSync(this.bundledPlugin)) {
      throw new UserError('This launcher was built without the Cubora plugin. Run "npm run plugin" first, or use a finished download.');
    }
    await this.putPlugin(this.bundledPlugin);
    return { version: this.version, sha256: await sha256(this.bundledPlugin) };
  }

  async putPlugin(source) {
    const target = this.file('plugins', 'minecord.jar');
    await fs.promises.mkdir(path.dirname(target), { recursive: true });
    await fs.promises.copyFile(source, `${target}.new`);
    await fs.promises.rename(`${target}.new`, target);
  }

  /** For hosting providers: just the plugin, saved where the user wants it. */
  async savePlugin(target) {
    if (!fs.existsSync(this.bundledPlugin)) throw new UserError('This launcher was built without the Cubora plugin.');
    await fs.promises.copyFile(this.bundledPlugin, target);
  }

  // ---- running -------------------------------------------------------------------------------------

  async start() {
    this.needInstalled();
    this.needOff();
    const { data } = this.store;
    await this.job('start', async (options) => {
      const port = Number(properties.read(this.file('server.properties'))['server-port']) || 25565;
      if (!(await portIsFree(port))) {
        throw new UserError(`Something else already uses port ${port}, most likely another Minecraft server. Close it, or choose another port under Server settings.`);
      }
      // Both are quick when nothing is missing, and repair the server when something was deleted.
      const javaPath = await ensureJava(data.paper.javaMinimum, path.join(this.dataDir, 'java'), options('java'));
      if (javaPath !== data.javaPath) this.store.set({ javaPath });
      if (!fs.existsSync(this.file(data.paper.jar))) this.store.set({ paper: await paper.installPaper(data.paper.version, this.store.serverDir, options('paper')) });
      if (!fs.existsSync(this.file('plugins', 'minecord.jar'))) this.store.set({ plugin: await this.placeBundledPlugin() });
      if (data.dailyBackup && fs.existsSync(this.file('world'))) {
        const last = backups.list(this.store.backupDir).find((one) => one.kind === 'automatic');
        if (!last || Date.now() - last.created > DAY) {
          this.emit('progress', { step: 'backup', done: 0, total: 0 });
          // A failed backup is worth a warning, not a server that stays off.
          await this.makeBackup('automatic').catch((error) => this.complain(error));
        }
      }
      const env = { ...process.env };
      delete env.MINECORD_TOKEN;
      const token = this.token();
      if (token) env.MINECORD_TOKEN = token;
      this.server.start({ java: javaPath, args: this.arguments(), cwd: this.store.serverDir, env });
    });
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
    await this.server.stop();
    await this.start();
  }

  async afterStart() {
    const { data } = this.store;
    const { pendingProfile, pendingSettings, pendingCommands } = data;
    this.notice('ok', 'The server is on.');
    if (pendingProfile) {
      await this.applyStyle(pendingProfile);
      this.store.set({ pendingProfile: null });
    }
    for (const command of pendingCommands) this.server.command(command);
    const keys = Object.keys(pendingSettings);
    if (keys.length) await this.server.ask(keys.map((key) => `settings set ${key} ${pendingSettings[key]}`), () => false, { firstMs: 1000 });
    this.store.set({ pendingSettings: {}, pendingCommands: [] });
    await this.readFeatures();
    const missed = keys.filter((key) => {
      const target = features.find(this.store.data.features, key);
      if (!target) return false;
      const now = target.setting ? target.setting.value : target.module.status === 'off' ? 'off' : 'on';
      return now !== pendingSettings[key];
    });
    if (missed.length) this.notice('warn', `Cubora did not accept: ${missed.join(', ')}. The console says why.`);
  }

  afterExit({ code, expected, uptimeMs, ready }) {
    if (expected) {
      this.changed();
      return;
    }
    if (this.quitting) return;
    if (!ready) {
      this.notice('error', this.explain() || `The server closed while it was starting (code ${code}). The last lines of the console say why.`);
      return;
    }
    const now = Date.now();
    this.crashes = this.crashes.filter((at) => now - at < 15 * 60_000).concat(now);
    if (this.store.data.restartAfterCrash && this.crashes.length < MAX_CRASHES) {
      this.notice('warn', `The server stopped by itself after ${Math.max(1, Math.round(uptimeMs / 60_000))} min. It is being started again.`);
      this.start().catch((error) => this.complain(error));
    } else {
      this.notice('error', 'The server stopped by itself and stays off. The last lines of the console say why.');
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

  // ---- players -------------------------------------------------------------------------------------

  player(action, name) {
    this.needInstalled();
    const commands = {
      kick: `kick ${name}`, ban: `ban ${name}`, pardon: `pardon ${name}`, op: `op ${name}`, deop: `deop ${name}`,
      allow: `whitelist add ${name}`, disallow: `whitelist remove ${name}`,
    };
    if (!Object.hasOwn(commands, action)) throw new UserError('Unknown action.');
    if (!PLAYER.test(name)) throw new UserError('That is not a Minecraft name.');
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

  /** Saves server.properties. Minecraft reads it at the start only. */
  saveSettings({ memoryMb, restartAfterCrash, dailyBackup, ...changes }) {
    this.needInstalled();
    const checked = this.checkSettings(changes);
    const own = {};
    if (memoryMb !== undefined) own.memoryMb = this.checkMemory(memoryMb);
    if (restartAfterCrash !== undefined) own.restartAfterCrash = Boolean(restartAfterCrash);
    if (dailyBackup !== undefined) own.dailyBackup = Boolean(dailyBackup);
    if ('white-list' in checked) checked['enforce-whitelist'] = checked['white-list'];
    if (Object.keys(checked).length) properties.write(this.file('server.properties'), checked);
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

  async applyStyle(id) {
    if (!styles.some((one) => one.id === id)) throw new UserError('Unknown server style.');
    // The first line only shows the plan; Cubora applies what it showed last.
    await this.server.ask([`profiles apply ${id}`, `profiles apply ${id} confirm`], () => false, { firstMs: 3000 });
  }

  async changeStyle(id) {
    this.needInstalled();
    if (this.server.state !== 'running') {
      if (!styles.some((one) => one.id === id)) throw new UserError('Unknown server style.');
      this.store.set({ pendingProfile: id });
      this.changed();
      return 'Saved. It applies at the next start.';
    }
    await this.applyStyle(id);
    await this.readFeatures();
    return 'The server style has changed. /profiles undo in the console puts it back.';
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

  forgetBot() {
    this.store.set({ token: null, bot: null });
    this.changed();
  }

  invite() {
    return discord.inviteUrl(this.store.data.bot?.id);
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
      if (live) {
        const saved = await this.server.ask(['save-off', 'save-all flush'], (text) => text.startsWith('Saved the game'), { idleMs: 300, firstMs: 60_000 });
        if (!saved.length && this.server.state === 'running') this.server.command('save-on');
        if (!saved.length) throw new UserError('The server did not finish saving its world, so no backup was made. Stop the server and try again.');
      }
      try {
        await this.makeBackup('manual');
      } finally {
        if (live && this.server.state === 'running') this.server.command('save-on');
      }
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
      const installed = chosen.paper === data.paper.version ? data.paper : await paper.installPaper(chosen.paper, this.store.serverDir, options('paper'));
      const aside = await backups.restore(this.store.serverDir, this.store.backupDir, id);
      this.store.set({ paper: installed, plugin: chosen.plugin || data.plugin });
      return aside;
    });
  }

  async deleteBackup(id) {
    this.needInstalled();
    await backups.remove(this.store.backupDir, id);
    this.changed();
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
    await this.job('update', async (options) => {
      await this.backupBeforeUpdate();
      const old = data.paper.jar;
      const minimum = await paper.javaMinimum(version);
      const javaPath = await ensureJava(minimum, path.join(this.dataDir, 'java'), options('java'));
      const installed = await paper.installPaper(version, this.store.serverDir, options('paper'));
      this.store.set({ paper: installed, javaPath });
      if (old !== installed.jar) await fs.promises.rm(this.file(old), { force: true });
    });
    await this.checkUpdates();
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
      const file = path.join(this.dataDir, 'download', 'minecord.jar');
      await download(release.jar.url, file, { sha256: release.jar.sha256, size: release.jar.size, ...options('plugin') });
      await this.putPlugin(file);
      await fs.promises.rm(file, { force: true });
      this.store.set({ plugin: { version: release.version, sha256: release.jar.sha256 } });
    });
    await this.checkUpdates();
  }

  async backupBeforeUpdate() {
    if (!fs.existsSync(this.file('world'))) return;
    this.emit('progress', { step: 'backup', done: 0, total: 0 });
    await this.makeBackup('before update');
  }
}

module.exports = { Launcher, SERVER_SETTINGS };
