'use strict';

const { app, BrowserWindow, Menu, Notification, Tray, clipboard, dialog, globalShortcut, ipcMain, nativeTheme, net, powerSaveBlocker, safeStorage, session, shell, systemPreferences, nativeImage } = require('electron');
const fs = require('node:fs');
const path = require('node:path');
const { pathToFileURL } = require('node:url');
const network = require('./core/net');
const discord = require('./core/discord');
const hosts = require('./core/hosts');
const oldName = require('./core/old-name');
const { theme } = require('./core/themes');
const { translator } = require('../renderer/words');
const setups = require('./core/setups');
const ownWorld = require('./core/own-world');
const paper = require('./core/paper');
const sounds = require('./core/sounds');
const selfUpdate = require('./core/self-update');
const places = require('./core/places');
const { Launcher } = require('./core/launcher');
const { PhoneControl } = require('./core/phone');
const { Widget } = require('./widget-window');
const { UserError } = network;

app.setPath('userData', oldName.settingsFolder(app.getPath('appData'), app.getPath('userData')));

const PAGE = path.join(__dirname, '..', 'renderer', 'index.html');
const PAGE_URL = pathToFileURL(PAGE).href;

/** The only web pages the app opens, always in the user's own browser. */
const LINKS = {
  eula: 'https://aka.ms/MinecraftEULA',
  project: 'https://github.com/botikaolife/cubora',
  translating: 'https://github.com/botikaolife/cubora/blob/main/docs/TRANSLATING.md',
  community: 'https://discord.gg/YEbB3juR5r',
  translationFile: 'https://github.com/botikaolife/cubora/blob/main/translations/en/all.yml',
  youtube: 'https://www.youtube.com/@getcubora',
  tiktok: 'https://www.tiktok.com/@getcubora',
  instagram: 'https://www.instagram.com/getcubora/',
  source: 'https://github.com/botikaolife/cubora',
  licence: 'https://github.com/botikaolife/cubora/blob/main/NOTICE.md',
  problems: 'https://github.com/botikaolife/cubora/issues',
  releases: 'https://github.com/botikaolife/cubora/releases',
  addons: 'https://github.com/botikaolife/cubora/blob/main/docs/ADDONS.md',
  addonExample: 'https://github.com/botikaolife/cubora/tree/main/examples/addon',
  apiDocs: 'https://github.com/botikaolife/cubora/blob/main/docs/API.md',
  codeMap: 'https://github.com/botikaolife/cubora/blob/main/docs/CODE_MAP.md',
  firstTasks: 'https://github.com/botikaolife/cubora/blob/main/docs/FIRST_TASKS.md',
  contributing: 'https://github.com/botikaolife/cubora/blob/main/CONTRIBUTING.md',
  discordApps: 'https://discord.com/developers/applications',
  playit: 'https://playit.gg',
  playitTunnels: 'https://playit.gg/account/tunnels',
  playitAbout: 'https://playit.gg/support/',
  playitComputers: 'https://playit.gg/account/agents',
  modrinth: 'https://modrinth.com/plugins',
  ...Object.fromEntries(hosts.map((host) => [`host-${host.id}`, host.url])),
};

let window = null;
let updating = false;
let launcher = null;
let blocker = null;
let desktopWidget = null;
let tray = null;
let phone = null;
let lines = [];

function send(event, value) {
  if (window && !window.isDestroyed()) window.webContents.send(event, value);
}

// The operating system's key store where there is one (Windows, macOS, most Linux desktops).
function protect(text) {
  if (safeStorage.isEncryptionAvailable()) return `safe:${safeStorage.encryptString(text).toString('base64')}`;
  return `plain:${Buffer.from(text).toString('base64')}`; // the file is readable by this user only
}

function reveal(stored) {
  const bytes = Buffer.from(stored.slice(stored.indexOf(':') + 1), 'base64');
  return stored.startsWith('safe:') ? safeStorage.decryptString(bytes) : bytes.toString();
}

const fileName = (name) => name.replace(/[^\p{L}\p{N} _-]/gu, '').trim().slice(0, 40) || 'server';

async function askWhere(title, name, kind) {
  const { canceled, filePath } = await dialog.showSaveDialog(window, { title: t(title), defaultPath: path.join(app.getPath('downloads'), name), filters: [{ name: t(kind), extensions: [name.split('.').pop()] }] });
  return canceled ? null : filePath;
}

/** How Google knows this app. Written when the installer is built (tools/copy-plugin.js); without it, no sign-in is offered. */
function googleClient(resources) {
  try {
    return JSON.parse(fs.readFileSync(path.join(resources, 'google.json'), 'utf8'));
  } catch {
    return {};
  }
}

/** The only thing the window may use is the microphone, for the Sounds page. */
async function mayUse(contents, permission, details) {
  const microphone = permission === 'media' && details.mediaTypes?.length === 1 && details.mediaTypes[0] === 'audio';
  if (!microphone || contents !== window?.webContents || contents.getURL().split('#')[0] !== PAGE_URL) return false;
  return process.platform === 'darwin' ? systemPreferences.askForMediaAccess('microphone') : true;
}

/** What a page may ask for the open server: the name of the action, and what is done with its arguments. */
const forServer = {
  start: (server, takeOver) => server.start({ takeOver: takeOver === true }),
  stop: (server) => { server.stop(); },
  restart: (server) => server.restart(),
  kill: (server) => server.server.kill(),
  command: (server, line) => server.command(line),
  player: (server, action, name) => server.player(action, String(name)),
  saveSettings: (server, changes) => server.saveSettings(changes),
  setFeature: (server, key, value) => server.setFeature(String(key), value),
  passwordCode: (server, name) => server.passwordCode(String(name)),
  setPasswordLogin: (server, on) => server.setPasswordLogin(on === true),
  head: (server, name) => server.head(String(name)),
  world: (server, action, id) => server.worldAction(String(action), id),
  readWorld: (server) => server.readWorld(),
  setRule: (server, id, on) => server.setRule(String(id), on === true),
  readWorlds: (server) => server.readWorlds(),
  readSettings: (server) => server.readSettings(),
  readDiscordSettings: (server, id) => server.readDiscordSettings(id === null ? null : String(id)),
  setOnDiscord: (server, id, key, value) => server.setOnDiscord(String(id), String(key), value),
  readDiscordSetup: (server, id, given) => server.readDiscordSetup(String(id), given),
  buildDiscord: (server, id, given, old) => server.buildDiscord(String(id), given, Array.isArray(old) ? old.map(String) : []),
  postOnDiscord: (server, id, part, channel) => server.postOnDiscord(String(id), String(part), String(channel)),
  writeAsBot: (server, channel, text) => server.writeAsBot(String(channel), text),
  botProfile: (server) => server.botProfile(),
  readKit: (server) => server.readKit(),
  changeKit: (server, change, value, amount) => server.changeKit(String(change), value, amount),
  createWorld: (server, kind, name, twists, features, from) => server.createWorld(String(kind), String(name), Array.isArray(twists) ? twists.map(String) : [], Array.isArray(features) ? features.map(String) : [], from ? String(from) : null),
  setSurvivalType: (server, type) => server.setSurvivalType(String(type)),
  setFeatures: (server, ids, on) => server.setFeatures(Array.isArray(ids) ? ids.map(String) : [], on === true),
  dropWaitingWorld: (server, id) => server.dropWaitingWorld(String(id)),
  setInWorld: (server, id, key, value) => server.setInWorld(String(id), String(key), value),
  copySetup: (server) => clipboard.writeText(setups.toCode(server.setup())),
  share: (server, folder, me) => server.share({ kind: 'folder', folder: String(folder) }, me),
  lookAtShared: (server) => server.turns.look(),
  shareNow: (server) => server.shareNow(),
  useTheirs: (server) => server.useTheirs(),
  setAutoSave: (server, on) => server.turns.mine && server.turns.set({ autoSave: on === true }),
  leaveShared: (server) => server.turns.leave(),
  worldTask: (server, task, id, name) => server.worldTask(String(task), String(id), name),
  renewWorld: (server, id, same) => server.renewWorld(String(id), same === true),
  plainWorld: (server, id) => server.plainWorld(String(id)),
  placeBuild: (server, id, file) => server.placeBuild(String(id), String(file)),
  villageLobby: (server) => server.villageLobby(),
  startOver: (server) => server.startOver(),
  connectBot: (server, token) => server.connectBot(token),
  checkBot: (server) => server.checkBot(),
  forgetBot: (server) => server.forgetBot(),
  botServers: (server) => server.botServers(),
  botChannels: (server, id) => server.botChannels(String(id)),
  sendBotTest: (server, channel) => server.sendBotTest(String(channel)),
  botTestArrived: (server) => server.botTestArrived(),
  saveBotProfile: (server, changes) => server.saveBotProfile(changes),
  backup: (server) => server.backup(),
  restoreBackup: (server, id) => server.restoreBackup(String(id)),
  deleteBackup: (server, id) => server.deleteBackup(String(id)),
  checkUpdates: (server) => server.checkUpdates(),
  updatePaper: (server, version) => server.updatePaper(String(version)),
  updatePlugin: (server) => server.updatePlugin(),
  setBedrock: (server, on) => server.setBedrock(on === true),
  connectBedrock: (server, text) => server.connectBedrock(String(text)),
  getAddress: (server) => launcher.friends.turnOn(server),
  newAddress: (server, bedrock) => launcher.friends.newAddress(server, bedrock === true),
  pasteBedrock: async (server) => server.connectBedrock(await clipboard.readText()),
  dropAddress: (server) => launcher.friends.turnOff(server),
  stats: (server) => server.stats(),
  worldLoad: (server) => server.worldLoad(),
  developerInfo: (server) => server.developerInfo(),
  plugins: (server) => server.plugins(),
  addPlugins: (server, files) => server.addPlugins(Array.isArray(files) ? files.slice(0, 50) : []),
  removePlugin: (server, file) => server.removePlugin(String(file)),
  togglePlugin: (server, file, on) => server.togglePlugin(String(file), on),
  searchPlugins: (server, text) => server.searchPlugins(String(text)),
  installPlugin: (server, id) => server.installPlugin(String(id)),
  setResourcePack: (server, url, required) => server.setResourcePack(String(url), required),
  requireResourcePack: (server, required) => server.requireResourcePack(required),
  removeResourcePack: (server) => server.removeResourcePack(),
  trySound: (_, samples) => sounds.prepare(samples),
  keepSound: (server, id, samples, voice) => server.keepSound(String(id), samples, String(voice || '')),
  removeTake: (server, file) => server.removeTake(String(file)),
  readTake: (server, file) => server.readTake(String(file)),
  giveSounds: (server) => server.giveSounds(),
  playForAll: (server, id) => server.playForAll(String(id)),
  sayLive: (server, samples) => server.sayLive(samples),
};

const actions = {
  ...Object.fromEntries(Object.entries(forServer).map(([name, run]) => [name, (...args) => run(launcher.current, ...args)])),

  state: () => launcher.snapshot(),
  lines: () => launcher.opened?.server.lines || [],
  open: (id) => launcher.open(id === null ? null : String(id)),
  forget: (id) => launcher.forget(String(id)),
  bringBack: (id) => launcher.bringBack(String(id)),
  dropRemoved: (id) => launcher.dropRemoved(String(id)),
  sizeOnDisk: (id) => launcher.sizeOnDisk(String(id)),
  deleteServer: (id, word) => launcher.deleteServer(String(id), String(word ?? '')),
  portClash: () => launcher.portClash(),
  stopServer: (id) => launcher.stopServer(String(id)),
  words: () => launcher.words(),
  setPreferences: (changes) => {
    const saved = launcher.setPreferences(changes);
    applyTheme(saved.theme);
    useLanguage();
    applyTray();
    if (changes?.liveKey !== undefined && !applyLiveKey()) {
      launcher.setPreferences({ liveKey: '' });
      throw new UserError('These keys are taken by another program. Choose other ones.');
    }
    return saved;
  },
  versions: () => launcher.versions(),
  suggestRoot: (name, from) => launcher.suggestRoot(String(name), from || null),
  pasteToken: async () => discord.pastedToken(await clipboard.readText()),
  prepareBot: (token) => launcher.prepareBot(token),
  dropSetupBot: () => launcher.dropSetupBot(),
  checkAddress: () => launcher.friends.check(),
  playitTunnels: () => launcher.friends.tunnels(),
  deleteTunnel: (id) => launcher.friends.deleteTunnel(String(id)),
  autostart: () => autostart(),
  setAutostart: (on) => autostart(on === true),
  cancelPlayit: () => launcher.friends.cancelClaim(),
  leavePlayit: () => launcher.friends.leave(),
  install: (options) => launcher.install(options),

  /** Fetches the newer launcher, then closes this one so that the new one can take its place and open again. */
  async updateLauncher() {
    if (!launcher.canUpdate) throw new UserError('This copy can not update itself. Download the newest one from the releases page.');
    if (updating) return;
    const stopFirst = () => {
      if (launcher.running().length || launcher.busy()) throw new UserError('Stop your servers first. The launcher closes to update.');
    };
    stopFirst();
    updating = true;
    try {
      const { autoUpdater } = require('electron-updater');
      await selfUpdate.install(autoUpdater, (done, total) => send('progress', { step: 'launcher', done, total }));
      stopFirst(); // one may have been started during the download
      quitting = true;
      await phone.stop();
      await launcher.close();
      autoUpdater.quitAndInstall(true, true);
    } finally {
      updating = false;
    }
  },
  cancel: () => launcher.cancelInstall(),
  widget: () => desktopWidget.info(),
  setWidget: (changes) => desktopWidget.change(changes || {}),

  phone: () => phone.info(),
  setPhone: (on) => phone.set(on === true),
  pairPhone: () => phone.pair(),
  stopPairing: () => phone.stopPairing(),
  removePhone: (id) => phone.remove(String(id)),
  setPhoneFar: (on) => phone.setFar(on === true),
  invitePhone: (server, role) => phone.invite(String(server), String(role)),
  dropPhoneInvite: (id) => phone.dropInvite(String(id)),
  usePhoneAddress: (address) => phone.useAddress(String(address)),

  /** Lets the user point at the server they already have, and tells what is in it. */
  async chooseServer() {
    const { canceled, filePaths } = await dialog.showOpenDialog(window, { title: t('Folder of your old server'), properties: ['openDirectory'] });
    return canceled ? null : { ...await launcher.inspect(filePaths[0]), from: filePaths[0] };
  },
  async chooseServerFile() {
    const { canceled, filePaths } = await dialog.showOpenDialog(window, { title: t('Your server as a file'), properties: ['openFile'], filters: [{ name: 'Server', extensions: ['zip', 'gz', 'tgz'] }] });
    return canceled ? null : { ...await launcher.unpackServer(filePaths[0]), file: path.basename(filePaths[0]) };
  },
  readSetup: (text) => launcher.readSetup(String(text)),
  async chooseSetup() {
    const { canceled, filePaths } = await dialog.showOpenDialog(window, { title: t('Setup from a friend'), properties: ['openFile'], filters: [{ name: 'Cubora setup', extensions: ['cubora', 'json'] }] });
    if (canceled) return null;
    if (fs.statSync(filePaths[0]).size > setups.MAX) throw new UserError('This is not a Cubora setup.');
    return launcher.readSetup(fs.readFileSync(filePaths[0], 'utf8'));
  },
  async saveSetup() {
    const setup = launcher.current.setup();
    const file = await askWhere('Save the setup', `${fileName(setup.name)}.cubora`, 'Cubora setup');
    if (file) fs.writeFileSync(file, JSON.stringify(setup, null, 2));
    return file;
  },
  async saveMoveFile() {
    const server = launcher.current;
    server.needOff();
    const file = await askWhere('Save the server as one file', `${fileName(server.store.data.name)}.zip`, 'Zip file');
    if (!file) return null;
    await server.saveMoveFile(file);
    shell.showItemInFolder(file);
    return file;
  },
  async chooseSharedFolder() {
    const { canceled, filePaths } = await dialog.showOpenDialog(window, { title: t('The folder you share with your friends'), properties: ['openDirectory', 'createDirectory'] });
    return canceled ? null : filePaths[0];
  },
  syncedFolders: () => places.synced({ home: app.getPath('home'), env: process.env, platform: process.platform }),
  /** A folder of its own for this server inside Google Drive and the like, so that nobody has to make one. */
  shareInSynced(name, me) {
    const found = places.synced({ home: app.getPath('home'), env: process.env, platform: process.platform }).find((one) => one.app === name);
    if (!found) throw new UserError(`${String(name)} was not found on this computer.`);
    const folder = path.join(found.folder, `Cubora ${fileName(launcher.current.store.data.name || 'server')}`);
    fs.mkdirSync(folder, { recursive: true });
    return launcher.current.share({ kind: 'folder', folder }, String(me || ''));
  },
  inspectShared: (folder) => launcher.inspectShared({ kind: 'folder', folder: String(folder) }),
  joinOnGoogle: (code) => launcher.joinOnGoogle(code ? String(code) : null),
  signIn: () => launcher.signIn(),
  signOut: () => launcher.signOut(),
  cancelSignIn: () => launcher.google.cancel(),
  shareWith: (email) => launcher.shareWith(email),
  sharedPeople: () => launcher.people(),
  uninvite: (id) => launcher.uninvite(String(id)),
  async chooseWorld(kind) {
    const file = kind === 'file';
    const { canceled, filePaths } = await dialog.showOpenDialog(window, {
      title: t('Your world'), properties: [file ? 'openFile' : 'openDirectory'],
      ...(file && { filters: [{ name: 'World', extensions: ['zip', 'gz', 'tgz'] }] }),
    });
    if (canceled) return null;
    return file ? launcher.unpackWorld(filePaths[0]) : ownWorld.inspect(filePaths[0]);
  },
  javaFor: (version) => paper.javaMinimum(String(version)),
  async chooseBuild() {
    const { canceled, filePaths } = await dialog.showOpenDialog(window, { title: t('A building'), properties: ['openFile'], filters: [{ name: 'Building', extensions: ['schem', 'nbt'] }] });
    return canceled ? null : filePaths[0];
  },
  async choosePlugins() {
    const { canceled, filePaths } = await dialog.showOpenDialog(window, { title: t('Plugin files'), properties: ['openFile', 'multiSelections'], filters: [{ name: 'Plugin', extensions: ['jar'] }] });
    return canceled ? [] : filePaths;
  },
  async chooseFolder() {
    const { canceled, filePaths } = await dialog.showOpenDialog(window, { title: t('Folder for your server'), properties: ['openDirectory', 'createDirectory'] });
    if (canceled) return null;
    launcher.checkRoot(filePaths[0]);
    return filePaths[0];
  },
  async savePlugin() {
    const { canceled, filePath } = await dialog.showSaveDialog(window, {
      title: t('Save the Cubora plugin'), defaultPath: path.join(app.getPath('downloads'), 'cubora.jar'), filters: [{ name: 'Plugin', extensions: ['jar'] }],
    });
    if (canceled) return null;
    await launcher.savePlugin(filePath);
    shell.showItemInFolder(filePath);
    return filePath;
  },
  async choosePicture() {
    const { canceled, filePaths } = await dialog.showOpenDialog(window, {
      title: t('Picture for the bot'), properties: ['openFile'], filters: [{ name: 'Pictures', extensions: ['png', 'jpg', 'jpeg', 'gif'] }],
    });
    if (canceled) return null;
    if (fs.statSync(filePaths[0]).size > 8 * 1024 * 1024) throw new UserError('This picture is larger than 8 MB. Choose a smaller one.');
    return discord.picture(fs.readFileSync(filePaths[0]));
  },
  async openFolder(which) {
    const { store } = launcher.current;
    const folders = {
      server: store.serverDir, plugins: path.join(store.serverDir, 'plugins'), backups: store.backupDir,
      logs: path.join(store.serverDir, 'logs'), cubora: oldName.dataFolder(store.serverDir),
    };
    if (!Object.hasOwn(folders, which)) throw new UserError('Unknown folder.');
    fs.mkdirSync(folders[which], { recursive: true });
    const problem = await shell.openPath(folders[which]);
    if (problem) throw new UserError(problem);
  },
  copy: (text) => clipboard.writeText(String(text).slice(0, 2000)),
  copyReport: () => clipboard.writeText(launcher.current.report()),
  inviteSetupBot: (smaller) => shell.openExternal(launcher.setupInvite(smaller === true)),
  openLink(name) {
    const bot = launcher.opened?.store.data.bot?.id;
    const url = name === 'invite' ? launcher.current.invite()
      : name === 'inviteSmaller' ? launcher.current.invite(true)
      : name === 'botPage' && /^\d+$/.test(bot || '') ? `https://discord.com/developers/applications/${bot}/bot`
        : name === 'playitClaim' ? launcher.friends.claim?.url
          : name === 'playitBedrock' ? bedrockPage()
          : name === 'playitSave' ? launcher.friends.loginLink()
            : Object.hasOwn(LINKS, name) ? LINKS[name] : null;
    if (!url) throw new UserError('Unknown page.');
    return shell.openExternal(url);
  },
};

ipcMain.handle('cubora', async (event, action, ...args) => {
  if (event.senderFrame?.url.split('#')[0] !== PAGE_URL || !Object.hasOwn(actions, action)) return { ok: false, error: 'Not allowed.' };
  try {
    return { ok: true, value: await actions[action](...args) };
  } catch (error) {
    if (!(error instanceof UserError)) console.error(error);
    return { ok: false, error: error instanceof UserError ? error.message : `Something went wrong: ${error.message}` };
  }
});

/* For the few texts the main process shows itself. */
let t = (text) => text;
function useLanguage() {
  t = translator(launcher.words());
}

/** The page of this server's own Bedrock address, where its settings are copied. */
function bedrockPage() {
  const id = launcher.current.store.data.bedrockTunnel?.id;
  return /^[\w-]+$/.test(id || '') ? `${LINKS.playitTunnels}/${id}` : LINKS.playitTunnels;
}

/** The shortcut for saying something live, also while the game is in front. False when it could not be had. */
function applyLiveKey() {
  globalShortcut.unregisterAll();
  const key = launcher.preferences().liveKey;
  return !key || globalShortcut.register(key, () => send('live-key'));
}

/** An icon next to the clock, for as long as the launcher may go on without its window. */
function applyTray() {
  const wanted = launcher.preferences().tray;
  if (!wanted) {
    tray?.destroy();
    tray = null;
    if (window && !window.isVisible()) showWindow(); // or there would be no way back to it
    return;
  }
  if (!tray) {
    const image = nativeImage.createFromPath(path.join(__dirname, '..', 'renderer', 'icon.png'));
    tray = new Tray(image.resize({ width: process.platform === 'win32' ? 16 : 22 }));
    tray.on('click', showWindow);
  }
  tray.setToolTip(trayText());
  tray.setContextMenu(Menu.buildFromTemplate([
    { label: t('Open Cubora'), click: showWindow },
    { label: t('Stop the servers and close'), click: () => askToQuit() },
  ]));
}

function trayText() {
  const names = launcher.running().map((one) => one.store.data.name);
  return names.length ? `Cubora: ${names.join(', ')}`.slice(0, 120) : 'Cubora';
}

/** Opening with the computer, in the tray. Only for an installed copy on a system that has a simple switch for it. */
function autostart(on) {
  const possible = app.isPackaged && process.platform === 'win32' && !process.windowsStore;
  if (!possible) return { possible, on: false };
  const args = ['--hidden'];
  if (on !== undefined) app.setLoginItemSettings({ openAtLogin: on, args });
  return { possible, on: app.getLoginItemSettings({ args }).openAtLogin };
}

/** Outside the window, because whoever waits for a server does something else meanwhile. */
function tellReady({ name }) {
  if (!Notification.isSupported() || window?.isFocused()) return;
  const message = new Notification({ title: t('The server is ready'), body: t(`${name} is on. Players can join now.`) });
  message.on('click', showWindow);
  message.show();
}

/** The window frame, its own dialogs and the background follow the launcher's theme. */
function applyTheme(id) {
  nativeTheme.themeSource = id === 'light' ? 'light' : 'dark';
  window?.setBackgroundColor(theme(id).window);
}

function connect() {
  launcher.on('state', (state) => {
    send('state', state);
    desktopWidget?.appear(); // the first server has come
    if (tray) tray.setToolTip(trayText());
    const on = launcher.running().length > 0;
    // Friends would be thrown out when the computer falls asleep. The screen may still turn off.
    if (on && blocker === null) blocker = powerSaveBlocker.start('prevent-app-suspension');
    if (!on && blocker !== null) {
      powerSaveBlocker.stop(blocker);
      blocker = null;
    }
  });
  launcher.on('ready', tellReady);
  launcher.on('line', (line) => {
    if (!lines.length) setTimeout(() => { if (lines.length) send('lines', lines); lines = []; }, 80);
    lines.push(line);
  });
  launcher.on('lines', (all) => {
    lines = []; // what still waited is in there
    send('reset', all);
  });
  launcher.on('progress', (progress) => send('progress', progress));
  launcher.on('notice', (notice) => send('notice', notice));
  launcher.on('record', (id) => {
    if (!window) return;
    // In front of the game for a moment, so that whoever asked sees it.
    if (window.isMinimized()) window.restore();
    window.setAlwaysOnTop(true);
    window.show();
    window.focus();
    window.setAlwaysOnTop(false);
    send('record', id);
  });
}

function createWindow(hidden) {
  window = new BrowserWindow({
    width: 1180,
    height: 780,
    minWidth: 860,
    minHeight: 600,
    backgroundColor: '#14181a',
    title: 'Cubora Launcher',
    icon: path.join(__dirname, '..', 'renderer', 'icon.png'),
    show: !hidden,
    webPreferences: { preload: path.join(__dirname, 'preload.js'), contextIsolation: true, sandbox: true, nodeIntegration: false, spellcheck: false },
  });
  window.webContents.setWindowOpenHandler(() => ({ action: 'deny' }));
  window.webContents.on('will-navigate', (event) => event.preventDefault());
  window.on('close', (event) => {
    if (quitting) return;
    if (tray) {
      event.preventDefault();
      window.hide();
      return;
    }
    if (!launcher.running().length && !launcher.busy()) return;
    event.preventDefault();
    askToQuit();
  });
  window.on('closed', () => {
    window = null;
    desktopWidget.close(); // the widget goes with the launcher
  });
  window.loadFile(PAGE);
}

function showWindow() {
  if (!window) return;
  if (window.isMinimized()) window.restore();
  window.show();
  window.focus();
}

let asking = false;
let quitting = false;
async function askToQuit() {
  if (asking) return;
  const running = launcher.running().length;
  if (!running && !launcher.busy()) {
    await quit();
    return;
  }
  asking = true;
  showWindow();
  const inTray = running > 0 && !tray; // the third way, offered to those who do not know it yet
  const { response } = await dialog.showMessageBox(window, {
    type: 'question',
    title: 'Cubora',
    message: t(running > 1 ? `Stop all ${running} servers and close?` : running ? 'Stop the server and close?' : 'A task is still running. Close anyway?'),
    detail: t(running
      ? 'A server only runs while the launcher is open. Everyone who is playing will be disconnected. The worlds are saved first. In the tray, the launcher goes on without its window; its icon is next to the clock.'
      : 'You can start the task again later.'),
    buttons: [running ? 'Stop and close' : 'Close', 'Keep open', ...(inTray ? ['Keep running in the tray'] : [])].map((text) => t(text)),
    defaultId: 1,
    cancelId: 1,
  });
  asking = false;
  if (response === 2) {
    launcher.setPreferences({ tray: true });
    applyTray();
    window?.hide();
  }
  if (response === 0) await quit();
}

async function quit() {
  quitting = true;
  await phone.stop();
  await launcher.close();
  app.quit();
}

if (!app.requestSingleInstanceLock()) {
  app.quit();
} else {
  app.on('second-instance', showWindow);
  app.on('activate', showWindow); // the Dock of a Mac
  app.on('window-all-closed', () => app.quit());
  app.on('before-quit', (event) => {
    if (launcher && !quitting && (launcher.running().length || tray)) {
      event.preventDefault();
      askToQuit();
    }
  });
  app.whenReady().then(() => {
    // Otherwise Chromium downloads a dictionary from Google.
    session.defaultSession.setSpellCheckerLanguages([]);
    session.defaultSession.setSpellCheckerEnabled(false);
    session.defaultSession.setPermissionRequestHandler((contents, permission, callback, details) => mayUse(contents, permission, details).then(callback, () => callback(false)));
    if (process.platform === 'win32' && app.isPackaged && !process.windowsStore) app.setAppUserModelId('io.github.botikaolife.cubora'); // or Windows shows no notifications
    network.useFetch((url, options) => net.fetch(url, options));
    // macOS needs a menu for copy and paste to work; the others look tidier without one.
    if (process.platform === 'darwin') Menu.setApplicationMenu(Menu.buildFromTemplate([{ role: 'appMenu' }, { role: 'editMenu' }, { role: 'windowMenu' }]));
    else Menu.setApplicationMenu(null);
    const resources = app.isPackaged ? process.resourcesPath : path.join(__dirname, '..', '..', 'resources');
    launcher = new Launcher({
      dataDir: app.getPath('userData'), version: app.getVersion(), bundledPlugin: path.join(resources, 'cubora.jar'), protect, reveal,
      openPage: (url) => shell.openExternal(url), googleClient: googleClient(resources),
      canUpdate: selfUpdate.possible({ packaged: app.isPackaged, platform: process.platform, env: process.env, windowsStore: process.windowsStore === true, resources }),
    });
    connect();
    createWindow(process.argv.includes('--hidden') && launcher.preferences().tray);
    applyTheme(launcher.preferences().theme);
    useLanguage();
    applyTray();
    applyLiveKey();
    launcher.recoverShared();
    launcher.friends.check(); // the addresses may have been deleted on the website meanwhile
    desktopWidget = new Widget({ launcher, showLauncher: showWindow, changed: (info) => send('widget', info) });
    desktopWidget.apply();
    phone = new PhoneControl({ launcher, actions: forServer, links: LINKS, folder: path.join(app.getPath('userData'), 'cloudflared'), protect, reveal });
    phone.on('changed', (info) => send('phone', info));
    phone.start().then(() => send('phone', phone.info()));
  });
}
