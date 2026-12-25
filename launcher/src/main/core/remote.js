'use strict';

/**
 * Phone control from outside the home network, without an account, a router setting or a server of ours.
 *
 * Cloudflare's own open source program (github.com/cloudflare/cloudflared) makes a "quick tunnel": an https address
 * that leads to one port of this computer, a new one at every start. The launcher writes the address, locked with a key
 * that only paired phones and open invitations have, under a secret name on ntfy.sh, where phones look it up. Both
 * services only ever carry messages that are locked with a phone's key, see phone.js.
 *
 * To move to a newer version of the program, change VERSION and the checksums. For the Mac, the list in Cloudflare's release
 * notes has the program inside the .tgz; the one of the .tgz is the "digest" of the file in GitHub's API.
 */

const { spawn } = require('node:child_process');
const { EventEmitter } = require('node:events');
const fs = require('node:fs');
const path = require('node:path');
const nacl = require('tweetnacl');
const { UserError, download, request } = require('./net');
const { run, TAR } = require('./run');
const sources = require('./sources');

const VERSION = '2026.12.2';
const PROGRAMS = {
  'win32-x64': { file: 'cloudflared-windows-amd64.exe', sha256: '6957105acaf646bd45a85f651057bde93738a7124dc41d6324f8abfe530a7264' },
  'linux-x64': { file: 'cloudflared-linux-amd64', sha256: '758796d8fdea3c095a6899865e50a7a80b99d12d63a6e0e881ac14dcb1da51c2' },
  'linux-arm64': { file: 'cloudflared-linux-arm64', sha256: '4dcab96c353485a9b7f3919c2762f2875560553469460c821a696b6f16e2d947' },
  'darwin-x64': { file: 'cloudflared-darwin-amd64.tgz', sha256: 'f64432dc7b116f78f70853900cc2bb2fd8bc2d9b38acd704b23dcdce2cacfa97', inside: 'cloudflared' },
  'darwin-arm64': { file: 'cloudflared-darwin-arm64.tgz', sha256: '9a01239dc2fbdb1af4b7ea7230db612069ae2e6a2ca4466ee70e18b04b7156e3', inside: 'cloudflared' },
};

const ADDRESS = /https:\/\/(?!api\.)[a-z0-9-]+\.trycloudflare\.com/; // it also names its API
const CONNECTED = /Registered tunnel connection/;
const START_MS = 60_000;
const AGAIN_MS = [5_000, 15_000, 60_000, 5 * 60_000]; // how long to wait after the first, second ... failure
const CHECK_MS = 5 * 60_000;
const TELL_MS = 6 * 3_600_000; // ntfy.sh keeps a message for 12 hours

/** The name the address is found under. Says nothing about the key. The same in phone-app/web/find.js. */
const topic = (key) => `cubora-${Buffer.from(nacl.hash(key)).toString('base64url').slice(0, 40)}`;

/** Downloads the program once and resolves with its path. */
async function ensureProgram(folder, options = {}) {
  const wanted = PROGRAMS[`${process.platform}-${process.arch}`];
  if (!wanted) throw new UserError('Cloudflare has no program for this kind of computer.');
  const target = path.join(folder, `${VERSION}-${wanted.file}`);
  await download(`${sources.cloudflared}/${VERSION}/${wanted.file}`, target, { sha256: wanted.sha256, ...options });
  if (wanted.inside) await run(TAR, ['-xf', target, '-C', folder]);
  const file = wanted.inside ? path.join(folder, wanted.inside) : target;
  if (process.platform !== 'win32') await fs.promises.chmod(file, 0o700);
  return file;
}

/** Emits "changed". `state` is off, starting, on, or problem; `url` is there while it is on. */
class Remote extends EventEmitter {
  /** @param {{ folder: string, key: Uint8Array, seal: Function, program?: Function, tell?: Function, reach?: Function }} options */
  constructor({ folder, key, seal, program = ensureProgram, tell = write, reach = answers }) {
    super();
    Object.assign(this, { folder, key, seal, program, tell, reach, state: 'off', url: null, problem: null, child: null, tries: 0, told: 0 });
  }

  become(state, { url = null, problem = null } = {}) {
    Object.assign(this, { state, url, problem });
    this.emit('changed');
  }

  /** Goes on until stop(): what ends or fails is started again. */
  start(port) {
    if (this.wanted) return;
    this.wanted = new AbortController();
    this.port = port;
    this.tries = 0;
    this.open(this.wanted.signal);
  }

  async open(signal) {
    this.become('starting', { problem: this.problem });
    try {
      const file = await this.program(this.folder, { signal });
      if (signal.aborted) return;
      const url = await this.launch(file, signal);
      await this.announce(url);
      if (signal.aborted) return;
      this.tries = 0;
      this.become('on', { url });
      this.watch(signal);
    } catch (error) {
      if (signal.aborted) return;
      if (!(error instanceof UserError)) console.error(error);
      this.again(signal, error instanceof UserError ? error.message : `The way in from outside could not be opened: ${error.message}`);
    }
  }

  again(signal, problem) {
    clearInterval(this.timer);
    this.kill();
    this.become('problem', { problem });
    const wait = AGAIN_MS[Math.min(this.tries, AGAIN_MS.length - 1)];
    this.tries += 1;
    this.retry = setTimeout(() => { if (!signal.aborted) this.open(signal); }, wait);
    this.retry.unref();
  }

  /** Resolves with the address once Cloudflare is connected. */
  launch(file, signal) {
    return new Promise((resolve, reject) => {
      // An own, empty configuration: one the user has for other tunnels would change what this one does.
      const settings = path.join(this.folder, 'empty.yml');
      fs.writeFileSync(settings, '');
      const child = spawn(file, ['tunnel', '--config', settings, '--no-autoupdate', '--url', `http://127.0.0.1:${this.port}`], { cwd: this.folder, windowsHide: true, stdio: ['ignore', 'ignore', 'pipe'] });
      this.child = child;
      let said = '';
      const timer = setTimeout(() => reject(new UserError('Cloudflare could not be reached. Check your internet connection.')), START_MS);
      child.stderr.setEncoding('utf8');
      child.stderr.on('data', (text) => {
        said = (said + text).slice(-20_000);
        const url = ADDRESS.exec(said)?.[0];
        if (url && CONNECTED.test(said)) {
          clearTimeout(timer);
          resolve(url);
        }
      });
      child.on('error', (error) => { clearTimeout(timer); reject(error); });
      child.on('exit', () => {
        clearTimeout(timer);
        if (this.child !== child) return; // ended by us
        this.child = null;
        const problem = 'The Cloudflare program closed by itself. A virus scanner may have stopped it, or Cloudflare is busy.';
        reject(new UserError(problem));
        if (!signal.aborted && this.state === 'on') this.again(signal, problem);
      });
    });
  }

  async announce(url) {
    await this.tell(topic(this.key), this.seal({ url, at: Date.now() }, this.key));
    this.told = Date.now();
  }

  /** A tunnel can be dropped on Cloudflare's side while the program still runs. */
  watch(signal) {
    let missed = 0;
    clearInterval(this.timer);
    this.timer = setInterval(async () => {
      const { url } = this;
      if (Date.now() - this.told > TELL_MS) await this.announce(url).catch(() => {}); // tried again next time
      missed = await this.reach(url) ? 0 : missed + 1;
      if (missed < 2 || signal.aborted || this.url !== url) return;
      this.again(signal, 'The connection to Cloudflare was lost.');
    }, CHECK_MS);
    this.timer.unref();
  }

  kill() {
    const { child } = this;
    this.child = null;
    child?.kill();
  }

  stop() {
    this.wanted?.abort();
    this.wanted = null;
    clearInterval(this.timer);
    clearTimeout(this.retry);
    this.kill();
    this.become('off');
  }
}

async function write(name, text) {
  const response = await request(`${sources.ntfy}/${name}`, { method: 'POST', body: text, signal: AbortSignal.timeout(20_000) });
  if (!response.ok) throw new UserError(`${new URL(sources.ntfy).host} answered with an error (${response.status}). Try again in a few minutes.`);
}

/** Whether the launcher is behind the address, seen from outside. It answers anything it does not know with 403. */
async function answers(url) {
  try {
    const response = await request(`${url}/do`, { method: 'POST', body: '{}', signal: AbortSignal.timeout(20_000) });
    return response.headers.get('x-cubora') === 'phone';
  } catch {
    return false;
  }
}

module.exports = { PROGRAMS, Remote, VERSION, ensureProgram, topic };
