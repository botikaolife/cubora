'use strict';

// Starts a finished launcher the way a user would and lets it set up, start and stop a real server:
//   node tools/try-app.js "<path to the app>" [folder for screenshots]
// Uses a new folder for the server, but the launcher's normal data folder, so it needs a computer without a set-up launcher.
const { spawn } = require('node:child_process');
const crypto = require('node:crypto');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');

const PORT = 9333;
const MINECRAFT = '1.21.11';
const [app, shots = 'screenshots'] = process.argv.slice(2);
const sleep = (ms) => new Promise((resolve) => { setTimeout(resolve, ms); });

async function until(what, seconds, check) {
  const end = Date.now() + seconds * 1000;
  for (;;) {
    const value = await check();
    if (value) return value;
    if (Date.now() > end) throw new Error(`Waited ${seconds} seconds for: ${what}`);
    await sleep(500);
  }
}

/** Talks to the window over Chromium's debugging port. */
async function openPage() {
  const target = await until('the window', 60, async () => {
    try {
      return (await (await fetch(`http://127.0.0.1:${PORT}/json`)).json()).find((one) => one.type === 'page' && one.url.includes('index.html'));
    } catch {
      return null;
    }
  });
  const socket = new WebSocket(target.webSocketDebuggerUrl);
  const waiting = new Map();
  let next = 0;
  socket.onmessage = ({ data }) => {
    const answer = JSON.parse(data);
    waiting.get(answer.id)?.(answer);
    waiting.delete(answer.id);
  };
  await new Promise((resolve, reject) => { socket.onopen = resolve; socket.onerror = reject; });
  const send = (method, params) => new Promise((resolve) => {
    waiting.set(++next, resolve);
    socket.send(JSON.stringify({ id: next, method, params }));
  });
  const run = async (name, expression) => {
    const { result } = await send('Runtime.evaluate', { expression, awaitPromise: true, returnByValue: true });
    if (result.exceptionDetails) throw new Error(`${name}: ${result.exceptionDetails.exception?.description}`);
    return result.result.value;
  };
  return {
    call: (action, ...args) => run(action, `window.cubora.call(${[action, ...args].map((one) => JSON.stringify(one)).join(', ')})`),
    /** Keeps a second of a tone as a recording; build computers have no microphone. */
    keepTone: (sound) => run('keepSound', `window.cubora.call('keepSound', ${JSON.stringify(sound)}, Float32Array.from({ length: 44100 }, (_, i) => Math.sin(i / 20) / 2))`),
    async shot(name) {
      const { result } = await send('Page.captureScreenshot', { format: 'png' });
      fs.mkdirSync(shots, { recursive: true });
      fs.writeFileSync(path.join(shots, `${process.platform}-${name}.png`), Buffer.from(result.data, 'base64'));
    },
  };
}

/** Whether the widget's window has an owner, which is the window with the desktop icons. */
function widgetOnDesktop() {
  const user32 = require('koffi').load('user32.dll');
  const window = user32.func('intptr_t __stdcall FindWindowW(str16 kind, str16 title)')(null, 'Cubora widget');
  return window && user32.func('intptr_t __stdcall GetWindow(intptr_t window, uint which)')(window, 4);
}

async function main() {
  const child = spawn(app, [`--remote-debugging-port=${PORT}`], { stdio: 'inherit' });
  child.on('error', (error) => { console.error(error); process.exit(1); });
  let page;
  try {
    page = await openPage();
    await sleep(2000);
    await page.shot('1-welcome');
    const { version } = await page.call('state');
    console.log(`Launcher ${version} opened on ${process.platform} ${process.arch}`);

    if (process.platform === 'win32') {
      await page.call('setWidget', { on: true });
      await until('the widget to belong to the desktop', 20, widgetOnDesktop);
      await page.call('setWidget', { on: false });
      console.log('The widget is on the desktop');
    }

    const phone = await page.call('setPhone', true);
    if (phone.problem || !phone.url) throw new Error(`Phone control is not on: ${phone.problem}`);
    const remote = `http://127.0.0.1:${new URL(phone.url).port}`;
    for (const file of ['/', '/nacl.js', '/ui.js', '/phone/app.js']) {
      const answer = await fetch(remote + file);
      if (!answer.ok || !(await answer.text())) throw new Error(`The phone does not get ${file}`);
    }
    await page.call('setPhone', false);
    console.log('The page for phones is handed out');

    const root = path.join(fs.mkdtempSync(path.join(os.tmpdir(), 'cubora-')), 'My server'); // a space, as many users have
    await page.call('install', { root, version: MINECRAFT, name: 'Test', features: ['homes'], worlds: [{ kind: 'lifesteal' }], memoryMb: 2048, maxPlayers: 5, difficulty: 'easy', whitelist: true, owner: '', eula: true });
    console.log(`Paper ${MINECRAFT}, Java and Cubora installed`);

    await page.keepTone('pig');
    await page.call('start');
    // The features come from the plugin itself, so this also shows that Cubora runs.
    const state = await until('the server and its features', 300, async () => {
      const now = await page.call('state');
      if (now.server.state === 'stopped') throw new Error('The server stopped by itself');
      return now.server.state === 'running' && now.features?.length && !now.waiting && now.worlds ? now : null;
    });
    if (!state.worlds.list.some((one) => one.kind === 'lifesteal')) throw new Error('The second world is missing');
    console.log(`Server on, ${state.features.length} features, ${state.worlds.list.length} worlds`);
    if (state.features.find((one) => one.id === 'sounds')?.status !== 'on') throw new Error('Own sounds are not on');
    const file = path.join(root, 'server', 'plugins', 'Cubora', 'sounds', 'pack.zip');
    const pack = await fetch(`http://127.0.0.1:25565/cubora/${crypto.createHash('sha1').update(fs.readFileSync(file)).digest('hex')}.zip`);
    if (!pack.ok || (await pack.arrayBuffer()).byteLength !== fs.statSync(file).size) throw new Error('The sound pack was not handed out');
    console.log('A recorded sound can be downloaded from the server');
    await sleep(2000);
    await page.shot('2-running');

    await page.call('stop');
    await until('the server to stop', 90, async () => (await page.call('state')).server.state === 'stopped');
    console.log('Server stopped');

    const copy = path.join(path.dirname(root), 'Copy');
    await page.call('install', { root: copy, from: path.join(root, 'server'), version: MINECRAFT, name: 'Copy', memoryMb: 2048, eula: true });
    const { servers } = await page.call('state');
    if (servers.length !== 2 || !fs.existsSync(path.join(copy, 'server', 'world', 'level.dat'))) throw new Error('The server was not brought in');
    await page.shot('3-brought-in');
    console.log('The server was brought in as a second one');

    // Friends run it in turns: shared by one, joined by the other, on the same computer.
    const folder = path.join(path.dirname(root), 'Shared folder');
    fs.mkdirSync(folder);
    await page.call('open', servers.find((one) => one.root === root).id);
    await page.call('start');
    await until('the server to share', 300, async () => { const now = await page.call('state'); return now.server.state === 'running' && !now.busy; });
    await page.call('share', folder, 'Anna'); // while it is on
    await page.call('stop');
    await until('the first world', 120, async () => { const now = await page.call('state'); return now.server.state === 'stopped' && !now.busy && !now.shared.holding; });
    const joined = path.join(path.dirname(root), 'Joined');
    await page.call('install', { root: joined, shared: { place: { kind: 'folder', folder }, me: 'Ben' }, memoryMb: 2048, eula: true });
    if (!fs.existsSync(path.join(joined, 'server', 'world', 'level.dat'))) throw new Error('The shared world is missing');
    await page.call('start');
    await until('the shared server', 300, async () => (await page.call('state')).server.state === 'running');
    await page.shot('4-shared');
    await page.call('stop');
    const { turn } = await until('the world to be given back', 120, async () => {
      const { shared } = await page.call('state');
      return !shared.holding && JSON.parse(fs.readFileSync(path.join(folder, 'cubora-shared.json'), 'utf8'));
    });
    if (turn !== 3) throw new Error(`The shared world is number ${turn}`);
    console.log('A friend ran the shared server and gave it back');
  } catch (error) {
    if (page) {
      await page.shot('failed').catch(() => {});
      console.error((await page.call('lines').catch(() => [])).slice(-60).map((line) => line.text ?? JSON.stringify(line)).join('\n'));
    }
    throw error;
  } finally {
    child.kill();
  }
}

main().then(() => process.exit(0), (error) => { console.error(error); process.exit(1); });
