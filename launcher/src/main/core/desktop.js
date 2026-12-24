'use strict';

/**
 * Windows only: keeps a window on the desktop, above the wallpaper and the icons, also after "Show desktop" (Win+D).
 * Wallpaper Engine and Lively draw behind the icons, so whatever belongs to the window with the icons is above them.
 */

const ICONS = 'SHELLDLL_DefView';
const OWNER = -8; // GWLP_HWNDPARENT

let user32;

/** The few calls Electron does not have, or null where they don't exist. */
function system() {
  if (user32 !== undefined) return user32;
  user32 = null;
  if (process.platform === 'win32') {
    try {
      const library = require('koffi').load('user32.dll');
      user32 = {
        find: library.func('intptr_t __stdcall FindWindowExW(intptr_t parent, intptr_t after, str16 kind, str16 title)'),
        setLong: library.func('intptr_t __stdcall SetWindowLongPtrW(intptr_t window, int index, intptr_t value)'),
        exists: library.func('bool __stdcall IsWindow(intptr_t window)'),
      };
    } catch (error) {
      console.error(error); // the widget is an ordinary window then
    }
  }
  return user32;
}

/** The window that holds the desktop icons. Live wallpaper programs can move the icons from Progman to a WorkerW. */
function iconsWindow(api) {
  for (const kind of ['Progman', 'WorkerW']) {
    for (let window = api.find(0, 0, kind, null); window; window = api.find(0, window, kind, null)) {
      if (api.find(window, 0, ICONS, null)) return window;
    }
  }
  return 0;
}

const handle = (window) => Number(window.getNativeWindowHandle().readBigInt64LE());

/** Makes a window belong to the desktop. Gives back the desktop's window, or 0 when there is none (yet). */
function attach(window, current = 0) {
  const api = system();
  if (!api) return 0;
  const icons = iconsWindow(api);
  if (icons && icons !== current) api.setLong(handle(window), OWNER, icons);
  return icons || current;
}

/** Whether the desktop's window is gone. Windows then also closes what belonged to it (Explorer restarted). */
function gone(icons) {
  return Boolean(icons) && !system().exists(icons);
}

module.exports = { attach, gone, handle };
