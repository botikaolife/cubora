'use strict';

const { app, BrowserWindow, Menu, clipboard, dialog, ipcMain, net, powerSaveBlocker, safeStorage, session, shell } = require('electron');
const fs = require('node:fs');
const path = require('node:path');
const { pathToFileURL } = require('node:url');
const network = require('./core/net');
const hosts = require('./core/hosts');
const { Launcher } = require('./core/launcher');
const { UserError } = network;

// The app was called MineCord Launcher. That name stays inside: it decides where the settings are kept and,
// on macOS and Linux, which key the saved bot token is locked with.
app.setName('MineCord Launcher');

const PAGE = path.join(__dirname, '..', 'renderer', 'index.html');
const PAGE_URL = pathToFileURL(PAGE).href;

/** The only web pages the app opens, always in the user's own browser. */
const LINKS = {
  eula: 'https://aka.ms/MinecraftEULA',
  project: 'https://github.com/botikaolife/minecord',
  problems: 'https://github.com/botikaolife/minecord/issues',
  releases: 'https://github.com/botikaolife/minecord/releases',
  discordApps: 'https://discord.com/developers/applications',
  playit: 'https://playit.gg',
  playitPlugin: 'https://hangar.papermc.io/playit/playit',
  ...Object.fromEntries(hosts.map((host) => [`host-${host.id}`, host.url])),
};

let window = null;
let launcher = null;
let blocker = null;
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

const actions = {
  state: () => launcher.snapshot(),
  lines: () => launcher.server.lines,
  versions: () => launcher.versions(),
  install: (options) => launcher.install(options),
  cancel: () => launcher.cancel(),
  start: () => launcher.start(),
  stop: () => { launcher.stop(); },
  restart: () => launcher.restart(),
  kill: () => launcher.server.kill(),
  command: (line) => launcher.command(line),
  player: (action, name) => launcher.player(action, String(name)),
  saveSettings: (changes) => launcher.saveSettings(changes),
  setFeature: (key, value) => launcher.setFeature(String(key), value),
  changeStyle: (id) => launcher.changeStyle(id),
  head: (name) => launcher.head(String(name)),
  world: (action) => launcher.worldAction(String(action)),
  readWorld: () => launcher.readWorld(),
  setRule: (id, on) => launcher.setRule(String(id), on === true),
  connectBot: (token) => launcher.connectBot(token),
  checkBot: () => launcher.checkBot(),
  forgetBot: () => launcher.forgetBot(),
  backup: () => launcher.backup(),
  restoreBackup: (id) => launcher.restoreBackup(String(id)),
  deleteBackup: (id) => launcher.deleteBackup(String(id)),
  checkUpdates: () => launcher.checkUpdates(),
  updatePaper: (version) => launcher.updatePaper(String(version)),
  updatePlugin: () => launcher.updatePlugin(),

  async chooseFolder() {
    const { canceled, filePaths } = await dialog.showOpenDialog(window, { title: 'Folder for your server', properties: ['openDirectory', 'createDirectory'] });
    return canceled ? null : filePaths[0];
  },
  async savePlugin() {
    const { canceled, filePath } = await dialog.showSaveDialog(window, {
      title: 'Save the Cubora plugin', defaultPath: path.join(app.getPath('downloads'), 'minecord.jar'), filters: [{ name: 'Plugin', extensions: ['jar'] }],
    });
    if (canceled) return null;
    await launcher.savePlugin(filePath);
    shell.showItemInFolder(filePath);
    return filePath;
  },
  async openFolder(which) {
    const { data } = launcher.store;
    if (!data.root) throw new UserError('Set up the server first.');
    const folders = { server: launcher.store.serverDir, plugins: path.join(launcher.store.serverDir, 'plugins'), backups: launcher.store.backupDir };
    if (!Object.hasOwn(folders, which)) throw new UserError('Unknown folder.');
    fs.mkdirSync(folders[which], { recursive: true });
    const problem = await shell.openPath(folders[which]);
    if (problem) throw new UserError(problem);
  },
  copy: (text) => clipboard.writeText(String(text).slice(0, 500)),
  open(name) {
    const bot = launcher.store.data.bot?.id;
    const url = name === 'invite' ? launcher.invite()
      : name === 'botPage' && /^\d+$/.test(bot || '') ? `https://discord.com/developers/applications/${bot}/bot`
        : Object.hasOwn(LINKS, name) ? LINKS[name] : null;
    if (!url) throw new UserError('Unknown page.');
    return shell.openExternal(url);
  },
};

ipcMain.handle('minecord', async (event, action, ...args) => {
  if (event.senderFrame?.url.split('#')[0] !== PAGE_URL || !Object.hasOwn(actions, action)) return { ok: false, error: 'Not allowed.' };
  try {
    return { ok: true, value: await actions[action](...args) };
  } catch (error) {
    if (!(error instanceof UserError)) console.error(error);
    return { ok: false, error: error instanceof UserError ? error.message : `Something went wrong: ${error.message}` };
  }
});

function connect() {
  launcher.on('state', (state) => {
    send('state', state);
    const on = state.server.state !== 'stopped';
    // Friends would be thrown out when the computer falls asleep. The screen may still turn off.
    if (on && blocker === null) blocker = powerSaveBlocker.start('prevent-app-suspension');
    if (!on && blocker !== null) {
      powerSaveBlocker.stop(blocker);
      blocker = null;
    }
  });
  launcher.on('line', (line) => {
    if (!lines.length) setTimeout(() => { send('lines', lines); lines = []; }, 80);
    lines.push(line);
  });
  launcher.on('progress', (progress) => send('progress', progress));
  launcher.on('notice', (notice) => send('notice', notice));
}

function createWindow() {
  window = new BrowserWindow({
    width: 1180,
    height: 780,
    minWidth: 860,
    minHeight: 600,
    backgroundColor: '#14181a',
    title: 'Cubora Launcher',
    icon: path.join(__dirname, '..', 'renderer', 'icon.png'),
    webPreferences: { preload: path.join(__dirname, 'preload.js'), contextIsolation: true, sandbox: true, nodeIntegration: false, spellcheck: false },
  });
  window.webContents.setWindowOpenHandler(() => ({ action: 'deny' }));
  window.webContents.on('will-navigate', (event) => event.preventDefault());
  window.on('close', (event) => {
    if (launcher.quitting || (launcher.server.state === 'stopped' && !launcher.busy)) return;
    event.preventDefault();
    askToQuit();
  });
  window.on('closed', () => { window = null; });
  window.loadFile(PAGE);
}

let asking = false;
async function askToQuit() {
  if (asking) return;
  asking = true;
  const running = launcher.server.state !== 'stopped';
  const { response } = await dialog.showMessageBox(window, {
    type: 'question',
    title: 'Cubora',
    message: running ? 'Stop the server and close?' : 'A task is still running. Close anyway?',
    detail: running
      ? 'The server only runs while the launcher is open. Everyone who is playing will be disconnected. The world is saved first. To keep playing, minimise the window instead.'
      : 'You can start the task again later.',
    buttons: [running ? 'Stop and close' : 'Close', 'Keep open'],
    defaultId: 1,
    cancelId: 1,
  });
  asking = false;
  if (response !== 0) return;
  launcher.quitting = true;
  launcher.cancel();
  await launcher.stop();
  app.quit();
}

if (!app.requestSingleInstanceLock()) {
  app.quit();
} else {
  app.on('second-instance', () => {
    if (!window) return;
    if (window.isMinimized()) window.restore();
    window.focus();
  });
  app.on('window-all-closed', () => app.quit());
  app.on('before-quit', (event) => {
    if (launcher && !launcher.quitting && launcher.server.state !== 'stopped') {
      event.preventDefault();
      askToQuit();
    }
  });
  app.whenReady().then(() => {
    // Otherwise Chromium downloads a dictionary from Google.
    session.defaultSession.setSpellCheckerLanguages([]);
    session.defaultSession.setSpellCheckerEnabled(false);
    session.defaultSession.setPermissionRequestHandler((_, __, callback) => callback(false));
    network.useFetch((url, options) => net.fetch(url, options));
    // macOS needs a menu for copy and paste to work; the others look tidier without one.
    if (process.platform === 'darwin') Menu.setApplicationMenu(Menu.buildFromTemplate([{ role: 'appMenu' }, { role: 'editMenu' }, { role: 'windowMenu' }]));
    else Menu.setApplicationMenu(null);
    const resources = app.isPackaged ? process.resourcesPath : path.join(__dirname, '..', '..', 'resources');
    launcher = new Launcher({
      dataDir: app.getPath('userData'), version: app.getVersion(), bundledPlugin: path.join(resources, 'minecord.jar'), protect, reveal,
    });
    connect();
    createWindow();
  });
}
