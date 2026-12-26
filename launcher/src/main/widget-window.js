'use strict';

/* The widget: a small window of its own that lives on the desktop. On where it can stay on the desktop (Windows), until the user switches it off. */

const { BrowserWindow, clipboard, ipcMain, screen } = require('electron');
const path = require('node:path');
const { pathToFileURL } = require('node:url');
const desktop = require('./core/desktop');
const widget = require('./core/widget');

const PAGE = path.join(__dirname, '..', 'widget', 'index.html');
const PAGE_URL = pathToFileURL(PAGE).href;
const SIZE = { width: 300, height: 262 };
const EVERY = 5000;

class Widget {
  /** @param {{ launcher: object, showLauncher: () => void, changed: (info: object) => void }} options */
  constructor({ launcher, showLauncher, changed }) {
    this.launcher = launcher;
    this.changed = changed; // tells the launcher's window, also when the widget's own × was used
    this.window = null;
    this.timer = null;
    this.icons = 0; // the desktop's own window, which the widget belongs to on Windows
    this.closing = false;
    this.appeared = false; // the default opens it once, not again after it was closed

    const own = (handler) => async (event) => (event.senderFrame?.url === PAGE_URL ? handler() : null);
    ipcMain.handle('widget:status', own(() => widget.status(this.launcher)));
    ipcMain.handle('widget:copy', own(async () => clipboard.writeText((await widget.status(this.launcher)).address || '')));
    ipcMain.handle('widget:show', own(showLauncher));
    ipcMain.handle('widget:words', own(() => this.launcher.words()));
    ipcMain.handle('widget:hide', own(() => this.change({ on: false })));
  }

  get settings() {
    return { on: process.platform === 'win32', onTop: false, x: null, y: null, ...this.launcher.store.data.widget };
  }

  save(values) {
    this.launcher.store.data.widget = { ...this.settings, ...values };
    this.launcher.store.save();
  }

  /** What the launcher's page shows. */
  info() {
    const { on, onTop } = this.settings;
    return { on, onTop };
  }

  change({ on, onTop }) {
    const values = {};
    if (typeof on === 'boolean') values.on = on;
    if (typeof onTop === 'boolean') values.onTop = onTop;
    this.save(values);
    this.apply();
    const info = this.info();
    this.changed(info);
    return info;
  }

  /** Opens or closes the window, as the settings say. */
  apply() {
    this.dropWallpapers();
    const { on, onTop } = this.settings;
    // One that nobody switched on waits for the first server, or it would show nothing.
    const chosen = this.launcher.store.data.widget?.on !== undefined;
    if (on && !this.window && (chosen || this.launcher.installed().length)) this.open();
    if (!on && this.window) this.window.close();
    if (this.window) this.window.setAlwaysOnTop(onTop);
  }

  /** For the default: opens once there is a server. */
  appear() {
    if (this.appeared || this.closing || this.window || !this.settings.on || !this.launcher.installed().length) return;
    this.apply();
  }

  /** The widget is above every wallpaper now, so the wallpapers of 1.0.0-beta.2 are not needed any more. */
  dropWallpapers() {
    const { wallpapers, ...settings } = this.launcher.store.data.widget || {};
    if (!wallpapers) return;
    for (const folder of Object.values(wallpapers)) {
      try {
        widget.removeWallpaper(folder);
      } catch { /* in use by its program; it can be deleted there */ }
    }
    this.launcher.store.data.widget = settings;
    this.launcher.store.save();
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
      focusable: process.platform !== 'win32', // clicked on the desktop, it must not come in front of the other windows
      backgroundColor: '#14181a', title: 'Cubora widget',
      webPreferences: { preload: path.join(__dirname, '..', 'widget', 'preload.js'), contextIsolation: true, sandbox: true, nodeIntegration: false, spellcheck: false },
    });
    this.window = window;
    this.appeared = true;
    this.icons = desktop.attach(window);
    // Live wallpaper programs move the desktop's icons to another window when they start, and Explorer makes a new one when it restarts.
    this.timer = setInterval(() => { this.icons = desktop.attach(window, this.icons); }, EVERY);
    window.webContents.setWindowOpenHandler(() => ({ action: 'deny' }));
    window.webContents.on('will-navigate', (event) => event.preventDefault());
    window.on('moved', () => {
      const [x, y] = window.getPosition();
      this.save({ x, y });
    });
    window.on('closed', () => {
      this.window = null;
      clearInterval(this.timer);
      // Closed by the user (Alt+F4, for example): it stays off. Closed because the launcher closes: it stays on.
      // Which of the two it is shows a moment later.
      setTimeout(() => { if (!this.closing && !this.window && this.settings.on) this.change({ on: false }); }, 500);
    });
    window.loadFile(PAGE);
  }

  /** The launcher is closing. */
  close() {
    this.closing = true;
    this.window?.destroy();
  }
}

module.exports = { Widget };
