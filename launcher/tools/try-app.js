'use strict';

// Starts a finished launcher the way a user would and lets it set up, start and stop a real server:
//   node tools/try-app.js "<path to the app>" [folder for screenshots]
// Uses a new folder for the server, but the launcher's normal data folder, so it needs a computer without a set-up launcher.
const { spawn } = require('node:child_process');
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
  return {
    async call(action, ...args) {
      const expression = `window.minecord.call(${[action, ...args].map((one) => JSON.stringify(one)).join(', ')})`;
      const { result } = await send('Runtime.evaluate', { expression, awaitPromise: true, returnByValue: true });
      if (result.exceptionDetails) throw new Error(`${action}: ${result.exceptionDetails.exception?.description}`);
      return result.result.value;
    },
    async shot(name) {
      const { result } = await send('Page.captureScreenshot', { format: 'png' });
      fs.mkdirSync(shots, { recursive: true });
      fs.writeFileSync(path.join(shots, `${process.platform}-${name}.png`), Buffer.from(result.data, 'base64'));
    },
  };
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

    const root = path.join(fs.mkdtempSync(path.join(os.tmpdir(), 'minecord-')), 'My server'); // a space, as many users have
    await page.call('install', { root, version: MINECRAFT, style: 'friends', memoryMb: 2048, motd: 'Test', maxPlayers: 5, difficulty: 'easy', whitelist: true, owner: '', eula: true });
    console.log(`Paper ${MINECRAFT}, Java and MineCord installed`);

    await page.call('start');
    // The features come from the plugin itself, so this also shows that MineCord runs.
    const state = await until('the server and its features', 300, async () => {
      const now = await page.call('state');
      if (now.server.state === 'stopped') throw new Error('The server stopped by itself');
      return now.server.state === 'running' && now.features?.length && !now.waiting ? now : null;
    });
    console.log(`Server on, ${state.features.length} features`);
    await sleep(2000);
    await page.shot('2-running');

    await page.call('stop');
    await until('the server to stop', 90, async () => (await page.call('state')).server.state === 'stopped');
    console.log('Server stopped');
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
