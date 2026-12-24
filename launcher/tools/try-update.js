'use strict';
// Temporary: makes a server with the last release, updates the app, and looks whether the server came along.
//   node tools/try-update.js before|after "<app>"
const { spawn } = require('node:child_process');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const [phase, app] = process.argv.slice(2);
const root = path.join(os.tmpdir(), 'Update test');
const plugins = path.join(root, 'server', 'plugins');
const sleep = (ms) => new Promise((r) => { setTimeout(r, ms); });
async function until(what, seconds, check) {
  const end = Date.now() + seconds * 1000;
  for (;;) { const v = await check(); if (v) return v; if (Date.now() > end) throw new Error(`Waited for ${what}`); await sleep(500); }
}
const has = (...p) => fs.existsSync(path.join(...p));
const must = (ok, what) => { console.log(ok ? 'ok  ' : 'FAIL', what); if (!ok) process.exitCode = 1; };
(async () => {
  const child = spawn(app, ['--remote-debugging-port=9333', ...(process.getuid?.() === 0 ? ['--no-sandbox'] : [])], { stdio: 'inherit' });
  const gone = new Promise((r) => { child.on('exit', r); });
  const target = await until('window', 60, async () => { try { return (await (await fetch('http://127.0.0.1:9333/json')).json()).find((o) => o.type === 'page' && o.url.includes('index.html')); } catch { return null; } });
  const socket = new WebSocket(target.webSocketDebuggerUrl); const waiting = new Map(); let n = 0;
  socket.onmessage = ({ data }) => { const a = JSON.parse(data); waiting.get(a.id)?.(a); };
  await new Promise((r) => { socket.onopen = r; });
  const bridge = phase === 'before' ? 'minecord' : 'cubora';
  const call = async (action, ...args) => {
    const { result } = await new Promise((r) => { waiting.set(++n, r); socket.send(JSON.stringify({ id: n, method: 'Runtime.evaluate', params: { expression: `window.${bridge}.call(${[action, ...args].map((a) => JSON.stringify(a)).join(',')})`, awaitPromise: true, returnByValue: true } })); });
    if (result.exceptionDetails) throw new Error(`${action}: ${result.exceptionDetails.exception?.description}`);
    return result.result.value;
  };
  await sleep(2000);
  const on = () => until('the server', 300, async () => { const s = await call('state'); if (s.server?.state === 'stopped') throw new Error('stopped by itself'); return s.server?.state === 'running' && s.features?.length && !s.waiting && s; });
  const say = async (text) => { await call('command', text); await sleep(1500); };
  const lines = async () => (await call('lines')).map((l) => l.text ?? String(l)).join('\n');
  if (phase === 'before') {
    fs.rmSync(root, { recursive: true, force: true });
    await call('install', { root, version: '1.21.11', name: 'Old one', features: ['homes', 'economy'], worlds: [], memoryMb: 2048, maxPlayers: 5, difficulty: 'easy', whitelist: true, owner: '', eula: true });
    await call('start'); await on();
    await say('settings set homes.default-limit 3'); await say('settings set islands.enabled on');
    await say('island admin createworld'); await say('island admin createworld'); await sleep(5000);
    console.log((await lines()).split('\n').slice(-6).join('\n'));
  } else {
    const appData = process.platform === 'win32' ? process.env.APPDATA : path.join(os.homedir(), '.config');
    must(has(appData, 'Cubora Launcher', 'launcher.json') && !has(appData, 'MineCord Launcher'), 'settings folder of the launcher moved');
    const s = await call('state');
    must(s.servers.length === 1 && s.servers[0].name === 'Old one', 'the server is in the list');
    await call('start'); await on();
    must(has(plugins, 'cubora.jar') && !has(plugins, 'minecord.jar'), 'one plugin file');
    must(has(plugins, 'Cubora', 'cubora.db') && !has(plugins, 'Minecord'), 'data folder moved');
    must(await until('islands', 40, async () => (await call('state')).features.find((f) => f.id === 'islands')?.status === 'on').catch(() => false), 'a switched on feature is still on');
    must(/minecord_islands/.test(await lines()), 'the old island world is loaded');
    await say('cubora check'); console.log((await lines()).split('\n').filter((l) => /Cubora/.test(l)).slice(-12).join('\n'));
  }
  await call('stop'); await until('stop', 90, async () => (await call('state')).server.state === 'stopped');
  socket.close(); child.kill(); await Promise.race([gone, sleep(8000)]);
  process.exit();
})().catch((e) => { console.error(e); process.exit(1); });
