'use strict';

/* The widget: a small window of its own, and keeping the widget wallpapers up to date. Off until the user wants it. */

const { BrowserWindow, clipboard, ipcMain, screen } = require('electron');
const path = require('node:path');
const { pathToFileURL } = require('node:url');
const widget = require('./core/widget');

const PAGE = path.join(__dirname, '..', 'widget', 'index.html');
const PAGE_URL = pathToFileURL(PAGE).href;
const SIZE = { width: 260, height: 190 };
const EVERY = 5000;

class Widget {
  /** @param {{ launcher: object, showLauncher: () => void, changed: (info: object) => void }} options */
  constructor({ launcher, showLauncher, changed }) {
    this.launcher = launcher;
    this.changed = changed; // tells the launcher's window, also when the widget's own × was used
    this.window = null;
    this.timer = null;
    this.closing = false;

    const own = (handler) => async (event) => (event.senderFrame?.url === PAGE_URL ? handler() : null);
    ipcMain.handle('widget:status', own(() => widget.status(this.launcher)));
    ipcMain.handle('widget:copy', own(async () => clipboard.writeText((await widget.status(this.launcher)).address || '')));
    ipcMain.handle('widget:show', own(showLauncher));
    ipcMain.handle('widget:hide', own(() => this.change({ on: false })));
  }

  get settings() {
    return { on: false, onTop: false, x: null, y: null, wallpapers: {}, ...this.launcher.store.data.widget };
  }

  save(values) {
    this.launcher.store.data.widget = { ...this.settings, ...values };
    this.launcher.store.save();
  }

  /** What the launcher's page shows. */
  async info() {
    const { on, onTop, wallpapers } = this.settings;
    const found = await widget.findPrograms();
    return {
      on, onTop,
      programs: Object.entries(widget.NAMES).map(([id, name]) => ({ id, name, found: Boolean(found[id]), added: Boolean(wallpapers[id]) }))
        .filter((program) => program.found || program.added),
    };
  }

  async change({ on, onTop }) {
    const values = {};
    if (typeof on === 'boolean') values.on = on;
    if (typeof onTop === 'boolean') values.onTop = onTop;
    this.save(values);
    this.apply();
    const info = await this.info();
    this.changed(info);
    return info;
  }

  async addWallpaper(id) {
    const found = await widget.findPrograms();
    const folder = widget.install(String(id), found[id]);
    this.save({ wallpapers: { ...this.settings.wallpapers, [id]: folder } });
    this.apply();
    await this.refresh();
    return this.info();
  }

  removeWallpaper(id) {
    const { [String(id)]: folder, ...wallpapers } = this.settings.wallpapers;
    widget.remove(folder);
    this.save({ wallpapers });
    this.apply();
    return this.info();
  }

  /** Opens or closes the window and starts or stops the clock, as the settings say. */
  apply() {
    const { on, onTop, wallpapers } = this.settings;
    if (on && !this.window) this.open();
    if (!on && this.window) this.window.close();
    if (this.window) this.window.setAlwaysOnTop(onTop);
    const needed = Object.keys(wallpapers).length > 0;
    if (needed && !this.timer) {
      this.timer = setInterval(() => this.refresh(), EVERY);
      this.refresh();
    }
    if (!needed && this.timer) {
      clearInterval(this.timer);
      this.timer = null;
    }
  }

  async refresh() {
    try {
      const value = await widget.status(this.launcher);
      for (const folder of Object.values(this.settings.wallpapers)) {
        try {
          widget.writeStatus(folder, value);
        } catch { /* the wallpaper was deleted in its program, or is being read right now */ }
      }
    } catch (error) {
      console.error(error);
    }
  }

  /** The saved place, unless that screen is gone; then the top right corner. */
  place() {
    const { x, y } = this.settings;
    const visible = x !== null && screen.getAllDisplays().some(({ workArea: a }) => x >= a.x - 100 && x < a.x + a.width - 100 && y >= a.y && y < a.y + a.height - 50);
    if (visible) return { x, y };
    const area = screen.getPrimaryDisplay().workArea;
    return { x: area.x + area.width - SIZE.width - 24, y: area.y + 24 };
  }

  open() {
    const window = new BrowserWindow({
      ...SIZE, ...this.place(),
      frame: false, resizable: false, maximizable: false, minimizable: false, fullscreenable: false, skipTaskbar: true,
      backgroundColor: '#14181a', title: 'Cubora widget',
      webPreferences: { preload: path.join(__dirname, '..', 'widget', 'preload.js'), contextIsolation: true, sandbox: true, nodeIntegration: false, spellcheck: false },
    });
    this.window = window;
    window.webContents.setWindowOpenHandler(() => ({ action: 'deny' }));
    window.webContents.on('will-navigate', (event) => event.preventDefault());
    window.on('moved', () => {
      const [x, y] = window.getPosition();
      this.save({ x, y });
    });
    window.on('closed', () => {
      this.window = null;
      // Closed by the user (Alt+F4, for example): it stays off. Closed because the launcher closes: it stays on.
      // Which of the two it is shows a moment later.
      setTimeout(() => { if (!this.closing && !this.window && this.settings.on) this.change({ on: false }); }, 500);
    });
    window.loadFile(PAGE);
  }

  /** The launcher is closing. The wallpapers are told, so they don't show a server that is gone. */
  close() {
    this.closing = true;
    clearInterval(this.timer);
    this.timer = null;
    for (const folder of Object.values(this.settings.wallpapers)) {
      try {
        widget.writeStatus(folder, { updated: 0 });
      } catch { /* gone */ }
    }
    this.window?.destroy();
  }
}

module.exports = { Widget };
