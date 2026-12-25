'use strict';

// Tries phone control from outside for real: node tools/try-remote.js
// With an APK of the phone app after it, that app does it too, on the Android that adb sees: node tools/try-remote.js Cubora-Phone.apk
// Downloads Cloudflare's program, opens a tunnel, leaves the address on ntfy.sh, and then does what a phone does, over the internet.
const { execFileSync } = require('node:child_process');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const nacl = require('tweetnacl');
const { Launcher } = require('../src/main/core/launcher');
const { PhoneControl } = require('../src/main/core/phone');

const code = fs.readFileSync(path.join(__dirname, '..', '..', 'phone-app', 'web', 'find.js'), 'utf8');
const { Computer } = new Function('window', `${code}; return { Computer };`)({ nacl });
const temporary = () => fs.mkdtempSync(path.join(os.tmpdir(), 'cubora-remote-'));
const sleep = (ms) => new Promise((resolve) => { setTimeout(resolve, ms); });

const adb = (...args) => execFileSync('adb', args, { maxBuffer: 64 * 1024 * 1024, timeout: 60_000 });

function shot(name) {
  fs.mkdirSync(path.join(__dirname, '..', 'screenshots'), { recursive: true });
  fs.writeFileSync(path.join(__dirname, '..', 'screenshots', `android-${name}.png`), adb('exec-out', 'screencap', '-p'));
}

/** Waits for a text on the screen and resolves with its middle. */
async function onScreen(text, seconds = 90) {
  const end = Date.now() + seconds * 1000;
  let seen = '';
  while (Date.now() < end) {
    try {
      adb('shell', 'uiautomator', 'dump', '/sdcard/screen.xml');
      seen = adb('exec-out', 'cat', '/sdcard/screen.xml').toString();
    } catch { /* the screen was moving */ }
    const node = [...seen.matchAll(/<node [^>]*>/g)].map(([one]) => one).find((one) => one.includes(`text="${text}"`));
    if (node) {
      const [left, top, right, bottom] = /bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"/.exec(node).slice(1).map(Number);
      return [(left + right) >> 1, (top + bottom) >> 1];
    }
    await sleep(1000);
  }
  throw new Error(`Not on the screen: ${text}. There was: ${[...seen.matchAll(/text="([^"]+)"/g)].map(([, one]) => one).join(' | ')}`);
}

async function tryApp(apk, link) {
  adb('logcat', '-c');
  adb('install', '-r', apk);
  try {
    adb('shell', 'am', 'start', '-W', '-a', 'android.intent.action.VIEW', '-d', `cubora://pair/${link.split('#pair=')[1]}`, 'io.github.botikaolife.cubora');
    const [x, y] = await onScreen('Connect');
    shot('1-invitation');
    adb('shell', 'input', 'tap', String(x), String(y));
    await onScreen('Test');
    await onScreen('Actions');
    shot('2-connected');
    adb('shell', 'am', 'force-stop', 'io.github.botikaolife.cubora');
    adb('shell', 'am', 'start', '-W', '-n', 'io.github.botikaolife.cubora/.MainActivity');
    await onScreen('Actions');
    const [mx, my] = await onScreen('More');
    adb('shell', 'input', 'tap', String(mx), String(my));
    await onScreen('My computers');
    shot('3-opened-again');
    console.log('The Android app connected, and was still connected after it was opened again');
  } catch (error) {
    shot('failed');
    const lines = (...from) => adb('logcat', '-d', ...from).toString().split('\n');
    console.log(lines('-b', 'crash').slice(-60).join('\n'));
    console.log(lines().filter((line) => /botikaolife|chromium|cr_|WebView/.test(line) && !/nativeloader/.test(line)).slice(-80).join('\n'));
    throw error;
  }
}

async function main() {
  const plain = { protect: (text) => text, reveal: (text) => text };
  const launcher = new Launcher({ dataDir: temporary(), version: '1.0.0', bundledPlugin: 'none', ...plain });
  const server = launcher.adopt(launcher.store.add({ name: 'Test', installed: true, root: temporary(), paper: { version: '1.21.11', build: 1 } }));
  launcher.store.data.phone = { on: true, port: 24680, phones: [] };
  const phone = new PhoneControl({ launcher, actions: {}, folder: temporary(), ...plain });
  await phone.start();
  try {
    const began = Date.now();
    await phone.setFar(true);
    while (phone.remote.state !== 'on') {
      if (Date.now() - began > 150_000) throw new Error(`Not ready: ${phone.remote.state}, ${phone.remote.problem}`);
      await sleep(500);
    }
    console.log(`Ready after ${Math.round((Date.now() - began) / 1000)} s`);
    const [, secret, beacon] = /#pair=([\w-]+)\.([\w-]+)$/.exec(phone.invite(server.id, 'helper').invites[0].link);
    const computer = new Computer({ beacon });
    let kept = null;
    for (let i = 0; !kept; i++) {
      try {
        kept = await computer.pair(secret, 'Test phone');
      } catch (error) {
        if (i > 3) throw error;
        await sleep(5000); // a new address takes a moment to be known everywhere
      }
    }
    console.log(`Paired after ${Math.round((Date.now() - began) / 1000)} s`);
    const friend = new Computer(kept);
    const { value } = await friend.send('look', undefined, [{}]);
    if (value.state.name !== 'Test' || value.state.phone.role !== 'helper') throw new Error('Not the state of the server');
    const start = Date.now();
    for (let i = 0; i < 10; i++) await friend.send('look', server.id, [{ tag: value.tag }]);
    console.log(`An answer takes ${Math.round((Date.now() - start) / 10)} ms`);
    const page = (await friend.send('page', null, [null])).value;
    console.log(`The page came: ${Math.round(JSON.stringify(page).length / 1024)} KB`);
    if (process.argv[2]) await tryApp(path.resolve(process.argv[2]), phone.invite(server.id, 'helper').invites[0].link);
  } finally {
    await phone.stop();
  }
}

main().then(() => process.exit(0), (error) => { console.error(error); process.exit(1); });
