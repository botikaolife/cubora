'use strict';

// Windows only. Shows the real widget over a stand-in for a live wallpaper, and checks that it can be seen and clicked:
//   npx electron tools/try-widget.js [folder for screenshots]
// The stand-in is put behind the desktop icons the way Wallpaper Engine and Lively do it. Moves the mouse and
// shows the desktop, so don't use the computer meanwhile.
const { app, BrowserWindow, desktopCapturer, screen } = require('electron');
const { execFileSync } = require('node:child_process');
const fs = require('node:fs');
const path = require('node:path');
const koffi = require('koffi');
const { Widget } = require('../src/main/widget-window');
const { handle } = require('../src/main/core/desktop');

const shots = process.argv[2] || 'screenshots';
const user32 = koffi.load('user32.dll');
const POINT = koffi.struct('POINT', { x: 'long', y: 'long' });
const api = {
  find: user32.func('intptr_t __stdcall FindWindowExW(intptr_t parent, intptr_t after, str16 kind, str16 title)'),
  send: user32.func('intptr_t __stdcall SendMessageTimeoutW(intptr_t window, uint message, uintptr_t w, intptr_t l, uint flags, uint wait, _Out_ uintptr_t *result)'),
  setParent: user32.func('intptr_t __stdcall SetParent(intptr_t window, intptr_t parent)'),
  at: user32.func('intptr_t __stdcall WindowFromPoint(POINT point)'),
  root: user32.func('intptr_t __stdcall GetAncestor(intptr_t window, uint flags)'),
  kind: user32.func('int __stdcall GetClassNameW(intptr_t window, _Out_ uint16_t *name, int size)'),
  cursor: user32.func('bool __stdcall SetCursorPos(int x, int y)'),
  mouse: user32.func('void __stdcall mouse_event(uint flags, uint x, uint y, uint data, uintptr_t extra)'),
};
const sleep = (ms) => new Promise((resolve) => { setTimeout(resolve, ms); });
const page = (html) => `data:text/html,${encodeURIComponent(html)}`;
let failed = 0;
let wallpaper;
process.on('uncaughtException', (e) => console.log('UNCAUGHT', e.stack));
process.on('exit', (c) => console.log('EXIT', c));
if (process.env.ONLY) setInterval(() => console.log('alive'), 1000);

function check(what, ok) {
  console.log(`${ok ? 'ok  ' : 'FAIL'} ${what}`);
  if (!ok) failed++;
}

function kindOf(window) {
  const name = Buffer.alloc(200);
  return name.toString('utf16le', 0, api.kind(window, name, 100) * 2);
}

const topAt = ({ x, y }) => api.root(api.at({ x, y }), 2);
const powershell = (command) => execFileSync('powershell.exe', ['-NoProfile', '-Command', command], { encoding: 'utf8' });

async function until(seconds, test) {
  for (const end = Date.now() + seconds * 1000; Date.now() < end; await sleep(250)) if (test()) return true;
  return false;
}

async function shot(name) {
  const { size } = screen.getPrimaryDisplay();
  const [source] = await desktopCapturer.getSources({ types: ['screen'], thumbnailSize: size });
  fs.mkdirSync(shots, { recursive: true });
  fs.writeFileSync(path.join(shots, `widget-${name}.png`), source.thumbnail.toPNG());
}

/** Where the desktop icons are and where a live wallpaper goes, for both ways Windows builds its desktop. */
function layers() {
  const progman = api.find(0, 0, 'Progman', null);
  api.send(progman, 0x052C, 0xD, 1, 0, 1000, [0]);
  for (let window = api.find(0, 0, 'WorkerW', null); window; window = api.find(0, window, 'WorkerW', null)) {
    if (api.find(window, 0, 'SHELLDLL_DefView', null)) return { icons: 'WorkerW', behind: api.find(0, window, 'WorkerW', null) };
  }
  return { icons: 'Progman', behind: api.find(progman, 0, 'WorkerW', null) || progman };
}

async function click({ x, y }) {
  api.cursor(x, y);
  api.mouse(2, 0, 0, 0, 0);
  api.mouse(4, 0, 0, 0, 0);
  await sleep(800);
}

async function round(name) {
  powershell('(New-Object -ComObject Shell.Application).MinimizeAll()');
  let opened = 0;
  const launcher = { store: { data: { widget: { on: true } }, save() {} }, opened: null, installed: () => [] };
  const widget = new Widget({ launcher, showLauncher: () => { opened++; }, changed() {} });
  widget.apply();
  await sleep(3000);
  const own = () => handle(widget.window);
  const { x, y, width, height } = widget.window.getBounds();
  const middle = { x: x + width - 40, y: y + 110 };
  const button = { x: x + 50, y: y + height - 25 };
  const over = (what) => { const top = topAt(middle); console.log(`     on top: ${kindOf(top)}`); check(what, top === own()); };
  over('the widget is above the wallpaper');
  await shot(`${name}-1`);
  powershell('(New-Object -ComObject Shell.Application).ToggleDesktop()');
  await sleep(2000);
  over('the widget stays after "Show desktop"');
  await shot(`${name}-2`);
  powershell('(New-Object -ComObject Shell.Application).ToggleDesktop()');
  await sleep(2000);
  await click(button);
  check('its button works', opened === 1);
  api.cursor(middle.x, middle.y);
  api.mouse(2, 0, 0, 0, 0);
  for (let i = 1; i <= 10; i++) { api.cursor(middle.x - i * 4, middle.y + i * 4); await sleep(30); }
  api.mouse(4, 0, 0, 0, 0);
  await sleep(500);
  console.log(`     moved to ${widget.window.getPosition()} from ${x},${y}`);
  check('it can be dragged, and the place is kept', widget.window.getPosition()[0] < x && launcher.store.data.widget.x === widget.window.getPosition()[0]);
  widget.window.setPosition(x, y);
  const other = new BrowserWindow({ x: x - 200, y, width: 300, height: 150 });
  other.loadURL(page('<body style="background:#fff">another window'));
  await sleep(1500);
  console.log(`     other window covers: ${topAt({ x: x + 50, y: y + 60 }) === handle(other)}`);
  await click(button);
  check('another window stays above the widget when the widget is clicked', topAt({ x: x + 50, y: y + 60 }) === handle(other));
  await shot(`${name}-3`);
  other.destroy();
  if (process.env.ONLY === 'nowall') wallpaper.destroy();
  if (process.env.ONLY === 'nowidget') widget.close();
  await sleep(1000);
  console.log('KILL');
  const before = widget.window;
  require('node:child_process').exec('powershell.exe -NoProfile -Command "Stop-Process -Name explorer -Force; Start-Sleep 5; if (-not (Get-Process explorer -ErrorAction SilentlyContinue)) { Start-Process explorer }; exit 0"', (e, out, err) => console.log('KILLED', e?.message, out, err));
  check('the widget is back after Explorer restarted', await until(25, () => widget.window && widget.window !== before && api.root(api.at(middle), 2) === own()));
  console.log(`     same window as before: ${widget.window === before}, on: ${launcher.store.data.widget.on}, on top: ${kindOf(topAt(middle))}`);
  // The live wallpaper program starts after the widget: the icons can move to another window.
  console.log(`     icons now in ${layers().icons}`);
  await sleep(6000);
  powershell('(New-Object -ComObject Shell.Application).ToggleDesktop()');
  await sleep(2000);
  over('it stays after "Show desktop" when the wallpaper program started later');
  await shot(`${name}-4`);
  widget.close();
  await sleep(500);
}

app.on('window-all-closed', () => {});
app.whenReady().then(async () => {
  const { icons, behind } = layers();
  console.log(`icons in ${icons}, wallpaper in ${kindOf(behind)}`);
  const { bounds } = screen.getPrimaryDisplay();
  wallpaper = new BrowserWindow({ ...bounds, frame: false, focusable: false });
  wallpaper.loadURL(page('<body style="margin:0;background:linear-gradient(120deg,#e0218a,#ffb000);height:100vh">'));
  api.setParent(handle(wallpaper), behind);
  await sleep(2000);
  await shot('0-wallpaper');
  await round('widget');
  console.log(failed ? `${failed} failed` : 'All good');
  app.exit(failed ? 1 : 0);
}).catch((error) => { console.log(error.stack); setTimeout(() => app.exit(1), 500); });
setTimeout(() => app.exit(2), 170_000);
